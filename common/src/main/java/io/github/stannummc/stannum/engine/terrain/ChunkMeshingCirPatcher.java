package io.github.stannummc.stannum.engine.terrain;

import io.github.stannummc.stannum.compat.OptimizationWarnings;
import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.IincInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.ArrayList;
import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.variable;
import static org.objectweb.asm.Opcodes.*;

/**
 * ASM {@code postApply} patcher for Target 2 (54%–57% Chunk Executor Allocation Elimination):
 * <ol>
 *   <li>Eliminates non-cancellable {@code CallbackInfoReturnable} (and {@code CallbackInfo}) allocations
 *       inside {@code ChunkBuilderMeshingTask.execute} whenever the target merged mixin handler never
 *       reads its callback parameter (notably Mekalus/Oculus {@code MixinChunkRenderRebuildTask}'s 4
 *       per-block {@code @Inject} handlers: {@code iris$setLocalPos}, {@code iris$wrapGetBlockLayer},
 *       {@code iris$wrapGetFluidLayer}, and {@code iris$resetContext}, plus any other mod's unused
 *       non-cancellable injections).</li>
 *   <li>Eliminates per-fluid-block {@code BlockPos.above()}, {@code new MutableBlockPos()},
 *       {@code Direction.Plane.HORIZONTAL} {@code ArrayItr}, and standing-water {@code Vec3} allocations
 *       inside Embeddium's {@code FluidRenderer}.</li>
 * </ol>
 *
 * <p>Kill-switch: {@code -Dstannum.chunkMeshingZeroCir=false}.
 */
public final class ChunkMeshingCirPatcher {
    public static final String PROPERTY = "stannum.chunkMeshingZeroCir";
    public static final boolean ENABLED = Boolean.parseBoolean(System.getProperty(PROPERTY, "true"));

    public static final String MESHING_TASK =
            "me.jellysquid.mods.sodium.client.render.chunk.compile.tasks.ChunkBuilderMeshingTask";
    public static final String FLUID_RENDERER =
            "me.jellysquid.mods.sodium.client.render.chunk.compile.pipeline.FluidRenderer";
    public static final String VIS_GRAPH = "net.minecraft.client.renderer.chunk.VisGraph";

    private static final String MESHING_INTERNAL = MESHING_TASK.replace('.', '/');
    private static final String FLUID_RENDERER_INTERNAL = FLUID_RENDERER.replace('.', '/');
    private static final String VIS_GRAPH_INTERNAL = VIS_GRAPH.replace('.', '/');
    private static final String VISIBILITY_SET_INTERNAL = "net/minecraft/client/renderer/chunk/VisibilitySet";
    private static final String COMPAT_INTERNAL = "io/github/stannummc/stannum/compat/embeddium/ChunkMeshingFastCompat";

    private static final String EXECUTE_DESC =
            "(Lme/jellysquid/mods/sodium/client/render/chunk/compile/ChunkBuildContext;"
                    + "Lme/jellysquid/mods/sodium/client/util/task/CancellationToken;)"
                    + "Lme/jellysquid/mods/sodium/client/render/chunk/compile/ChunkBuildOutput;";
    private static final String FLUID_RENDER_DESC =
            "(Lme/jellysquid/mods/sodium/client/world/WorldSlice;"
                    + "Lnet/minecraft/world/level/material/FluidState;"
                    + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/BlockPos;"
                    + "Lme/jellysquid/mods/sodium/client/render/chunk/compile/ChunkBuildBuffers;)V";
    private static final String FLUID_HEIGHT_DESC =
            "(Lnet/minecraft/world/level/BlockAndTintGetter;"
                    + "Lnet/minecraft/world/level/material/Fluid;"
                    + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)F";

    private static final String CI_INTERNAL = "org/spongepowered/asm/mixin/injection/callback/CallbackInfo";
    private static final String CIR_INTERNAL = CI_INTERNAL + "Returnable";
    private static final String CALLBACK_INIT_DESC = "(Ljava/lang/String;Z)V";
    private static final String MUTABLE_POS_INTERNAL = "net/minecraft/core/BlockPos$MutableBlockPos";

    private ChunkMeshingCirPatcher() {}

    public static boolean matchesMeshingTask(BytecodeProbe probe) {
        return probe.hasMethod(MESHING_TASK, "execute", EXECUTE_DESC);
    }

    public static boolean matchesFluidRenderer(BytecodeProbe probe) {
        return probe.hasMethod(FLUID_RENDERER, "render", FLUID_RENDER_DESC)
                && probe.hasMethod(FLUID_RENDERER, "fluidHeight", FLUID_HEIGHT_DESC);
    }

    public static boolean matchesVisGraph(BytecodeProbe probe) {
        return probe.hasField(VIS_GRAPH, "f_112953_", "Ljava/util/BitSet;")
                && probe.hasField(VIS_GRAPH, "f_112954_", "[I")
                && probe.hasField(VIS_GRAPH, "f_112955_", "I")
                && probe.hasMethod(VIS_GRAPH, "m_112958_", "()L" + VISIBILITY_SET_INTERNAL + ";")
                && probe.hasMethod(VIS_GRAPH, "m_112959_", "(I)Ljava/util/Set;");
    }

    /**
     * Scans {@code ChunkBuilderMeshingTask.execute} for every non-cancellable {@code CallbackInfoReturnable}
     * or {@code CallbackInfo} allocation whose target handler never reads its callback parameter, replaces
     * each 5-instruction {@code NEW ... INVOKESPECIAL} allocation with {@code ACONST_NULL}, and replaces
     * the local {@code new VisGraph()} allocation with a reusable worker-thread {@link ChunkMeshingFastCompat#borrowVisGraph()}.
     *
     * @return number of per-block/per-task callback allocations eliminated.
     */
    public static int patchMeshingTask(ClassNode target) {
        try {
            if (target == null || !MESHING_INTERNAL.equals(target.name) || !ENABLED) {
                return 0;
            }
            MethodNode execute = findMethod(target, "execute", EXECUTE_DESC);
            if (execute == null) {
                return 0;
            }
            patchMeshingVisGraphBorrow(execute);
            return stripUnusedNonCancellableCallbacks(target, execute);
        } catch (Throwable failure) {
            OptimizationWarnings.fallback("ChunkMeshingCirPatcher", "ChunkBuilderMeshingTask.execute", failure);
            return 0;
        }
    }

    /**
     * Patches {@code VisGraph.m_112958_()} ({@code resolve()}) to route through
     * {@code ChunkMeshingFastCompat.resolveVisGraph(BitSet, int, int[])}, eliminating all
     * {@code IntArrayFIFOQueue}, {@code int[]} resize/shrink, and {@code EnumSet} allocations.
     */
    public static boolean patchVisGraph(ClassNode target) {
        try {
            if (target == null || !VIS_GRAPH_INTERNAL.equals(target.name) || !ENABLED) {
                return false;
            }
            MethodNode resolve = findMethod(target, "m_112958_", "()L" + VISIBILITY_SET_INTERNAL + ";");
            if (resolve == null || !matchesOriginalVisGraphResolve(resolve)) {
                return false;
            }
            InsnList out = new InsnList();
            out.add(new VarInsnNode(ALOAD, 0));
            out.add(new FieldInsnNode(GETFIELD, VIS_GRAPH_INTERNAL, "f_112953_", "Ljava/util/BitSet;"));
            out.add(new VarInsnNode(ALOAD, 0));
            out.add(new FieldInsnNode(GETFIELD, VIS_GRAPH_INTERNAL, "f_112955_", "I"));
            out.add(new FieldInsnNode(GETSTATIC, VIS_GRAPH_INTERNAL, "f_112954_", "[I"));
            out.add(new MethodInsnNode(INVOKESTATIC, COMPAT_INTERNAL, "resolveVisGraph",
                    "(Ljava/util/BitSet;I[I)L" + VISIBILITY_SET_INTERNAL + ";", false));
            out.add(new InsnNode(ARETURN));

            resolve.instructions.clear();
            resolve.instructions.add(out);
            if (resolve.tryCatchBlocks != null) {
                resolve.tryCatchBlocks.clear();
            }
            if (resolve.localVariables != null) {
                resolve.localVariables.clear();
            }
            resolve.maxStack = 3;
            resolve.maxLocals = 1;
            return true;
        } catch (Throwable failure) {
            OptimizationWarnings.fallback("ChunkMeshingCirPatcher", VIS_GRAPH, failure);
            return false;
        }
    }

    /**
     * Patches Embeddium's {@code FluidRenderer} to eliminate per-fluid-block {@code BlockPos.above()},
     * {@code new MutableBlockPos()}, standing-fluid {@code getFlow()}, and {@code shouldRenderBackwardUpFace()}
     * {@code BlockPos.offset()} allocations.
     *
     * @return number of allocation sites patched (0..4).
     */
    public static int patchFluidRenderer(ClassNode target) {
        try {
            if (target == null || !FLUID_RENDERER_INTERNAL.equals(target.name) || !ENABLED) {
                return 0;
            }
            int patched = 0;

            MethodNode fluidHeight = findMethod(target, "fluidHeight", FLUID_HEIGHT_DESC);
            if (fluidHeight != null && patchFluidHeightAbove(fluidHeight)) {
                patched++;
            }

            MethodNode render = findMethod(target, "render", FLUID_RENDER_DESC);
            if (render != null) {
                if (patchFluidRenderScratchPos(render)) {
                    patched++;
                }
                if (patchFluidRenderGetFlow(render)) {
                    patched++;
                }
                if (patchFluidRenderBackwardUpFace(render)) {
                    patched++;
                }
            }
            return patched;
        } catch (Throwable failure) {
            OptimizationWarnings.fallback("ChunkMeshingCirPatcher", "FluidRenderer", failure);
            return 0;
        }
    }

    /**
     * Generic verifier-safe eliminator for non-cancellable unused {@code CallbackInfoReturnable} /
     * {@code CallbackInfo} allocations inside a target method (supports both inline-on-stack and
     * local-variable-stored Sponge Mixin patterns).
     */
    static int stripUnusedNonCancellableCallbacks(ClassNode owner, MethodNode method) {
        BytecodeInstructions body = BytecodeInstructions.of(method);
        AbstractInsnNode[] code = body.code();
        List<Integer> sitesToNull = new ArrayList<>();

        for (int i = 0; i <= code.length - 5; i++) {
            String cbInternal = matchNonCancellableAlloc(body, i);
            if (cbInternal == null) {
                continue;
            }
            int nextIdx = i + 5;
            if (nextIdx >= code.length) {
                continue;
            }
            AbstractInsnNode next = code[nextIdx];
            if (next instanceof VarInsnNode store && store.getOpcode() == ASTORE) {
                if (allLocalUsesAreUnusedHandlers(owner, body, nextIdx, store.var, cbInternal)) {
                    sitesToNull.add(i);
                }
            } else {
                if (stackValueFeedsUnusedHandler(owner, body, nextIdx, cbInternal)) {
                    sitesToNull.add(i);
                }
            }
        }

        if (sitesToNull.isEmpty()) {
            return 0;
        }

        for (int start : sitesToNull) {
            method.instructions.set(code[start], new InsnNode(ACONST_NULL));
            for (int k = 1; k < 5; k++) {
                method.instructions.remove(code[start + k]);
            }
        }
        return sitesToNull.size();
    }

    private static String matchNonCancellableAlloc(BytecodeInstructions body, int start) {
        AbstractInsnNode[] code = body.code();
        if (start < 0 || start + 5 > code.length) {
            return null;
        }
        int nextBoundary = body.boundaries().nextSetBit(start + 1);
        if (nextBoundary >= 0 && nextBoundary < start + 5) {
            return null;
        }
        if (!(code[start] instanceof TypeInsnNode type) || type.getOpcode() != NEW) {
            return null;
        }
        String desc = type.desc;
        if (!CIR_INTERNAL.equals(desc) && !CI_INTERNAL.equals(desc)) {
            return null;
        }
        if (code[start + 1].getOpcode() != DUP) {
            return null;
        }
        if (!(code[start + 2] instanceof LdcInsnNode ldc) || !(ldc.cst instanceof String)) {
            return null;
        }
        if (code[start + 3].getOpcode() != ICONST_0) {
            return null;
        }
        if (!member(INVOKESPECIAL, desc, "<init>", CALLBACK_INIT_DESC).test(code[start + 4])) {
            return null;
        }
        return desc;
    }

    private static boolean allLocalUsesAreUnusedHandlers(ClassNode owner, BytecodeInstructions body,
                                                         int storeIdx, int cirSlot, String cbInternal) {
        AbstractInsnNode[] code = body.code();
        int uses = 0;
        for (int i = 0; i < code.length; i++) {
            if (i == storeIdx) {
                continue;
            }
            AbstractInsnNode insn = code[i];
            if (insn instanceof IincInsnNode inc && inc.var == cirSlot) {
                return false;
            }
            if (insn instanceof VarInsnNode var && var.var == cirSlot) {
                if (var.getOpcode() != ALOAD) {
                    return false;
                }
                if (!stackValueFeedsUnusedHandler(owner, body, i + 1, cbInternal)) {
                    return false;
                }
                uses++;
            }
        }
        return uses > 0;
    }

    /**
     * Verifies that the callback reference currently on top of the operand stack at {@code startIdx}
     * flows strictly (within the same basic block, across pure argument loads) into a single
     * merged handler method on {@code owner} whose corresponding callback parameter local slot is never read.
     */
    private static boolean stackValueFeedsUnusedHandler(ClassNode owner, BytecodeInstructions body,
                                                        int startIdx, String cbInternal) {
        AbstractInsnNode[] code = body.code();
        int argsAfterCb = 0;
        for (int k = startIdx; k < code.length; k++) {
            if (k > startIdx && body.boundaries().get(k)) {
                return false;
            }
            AbstractInsnNode node = code[k];
            int op = node.getOpcode();

            if (node instanceof MethodInsnNode call) {
                if (argsAfterCb < 0) {
                    return false;
                }
                // Check if this call targets a merged handler method on owner.
                if (owner.name.equals(call.owner)
                        && (op == INVOKEVIRTUAL || op == INVOKESPECIAL || op == INVOKESTATIC)) {
                    Type[] argTypes = Type.getArgumentTypes(call.desc);
                    int cbArgIndex = argTypes.length - 1 - argsAfterCb;
                    if (cbArgIndex >= 0 && cbArgIndex < argTypes.length
                            && Type.OBJECT == argTypes[cbArgIndex].getSort()
                            && cbInternal.equals(argTypes[cbArgIndex].getInternalName())) {
                        MethodNode handler = findMethod(owner, call.name, call.desc);
                        return handler != null && isMergedOrHandler(handler)
                                && isCallbackParamUnused(handler, argTypes, cbArgIndex);
                    }
                }
                // Any non-handler call that consumes our callback ref (or modifies unknown stack depth) aborts.
                Type[] callArgs = Type.getArgumentTypes(call.desc);
                int consumed = callArgs.length + (op == INVOKESTATIC ? 0 : 1);
                if (consumed > argsAfterCb) {
                    return false;
                }
                int produced = Type.getReturnType(call.desc) == Type.VOID_TYPE ? 0 : 1;
                argsAfterCb = argsAfterCb - consumed + produced;
                continue;
            }

            if (node instanceof VarInsnNode) {
                if (op >= ILOAD && op <= ALOAD) {
                    argsAfterCb++;
                    continue;
                }
                return false;
            }
            if (op == ACONST_NULL || (op >= ICONST_M1 && op <= DCONST_1)
                    || node instanceof IntInsnNode || node instanceof LdcInsnNode) {
                argsAfterCb++;
                continue;
            }
            if (node instanceof FieldInsnNode) {
                if (op == GETSTATIC) {
                    argsAfterCb++;
                    continue;
                }
                if (op == GETFIELD && argsAfterCb >= 1) {
                    // Replaces receiver above CB with field value; argsAfterCb unchanged.
                    continue;
                }
                return false;
            }
            if (node instanceof TypeInsnNode && op == CHECKCAST && argsAfterCb >= 1) {
                continue;
            }
            return false;
        }
        return false;
    }

    private static boolean isMergedOrHandler(MethodNode handler) {
        return BytecodeInstructions.mergedOwner(handler) != null || handler.name.startsWith("handler$");
    }

    private static boolean isCallbackParamUnused(MethodNode handler, Type[] argTypes, int cbArgIndex) {
        if ((handler.access & (ACC_ABSTRACT | ACC_NATIVE)) != 0) {
            return false;
        }
        int slot = (handler.access & ACC_STATIC) == 0 ? 1 : 0;
        for (int i = 0; i < cbArgIndex; i++) {
            slot += argTypes[i].getSize();
        }
        for (AbstractInsnNode insn : handler.instructions) {
            if (insn instanceof VarInsnNode var && var.var == slot) {
                return false;
            }
            if (insn instanceof IincInsnNode inc && inc.var == slot) {
                return false;
            }
        }
        return true;
    }

    private static boolean patchFluidHeightAbove(MethodNode fluidHeight) {
        BytecodeInstructions body = BytecodeInstructions.of(fluidHeight);
        AbstractInsnNode[] code = body.code();
        int match = -1;
        for (int i = 0; i <= code.length - 4; i++) {
            if (body.matches(i, List.of(
                    variable(ALOAD, 1),
                    variable(ALOAD, 3),
                    member(INVOKEVIRTUAL, "net/minecraft/core/BlockPos", "m_7494_", "()Lnet/minecraft/core/BlockPos;"),
                    member(INVOKEINTERFACE, "net/minecraft/world/level/BlockAndTintGetter", "m_6425_",
                            "(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/material/FluidState;")))) {
                if (match >= 0) {
                    return false;
                }
                match = i;
            }
        }
        if (match < 0) {
            return false;
        }
        InsnList replacement = new InsnList();
        replacement.add(new VarInsnNode(ALOAD, 1));
        replacement.add(new VarInsnNode(ALOAD, 3));
        replacement.add(new MethodInsnNode(INVOKESTATIC, COMPAT_INTERNAL, "getFluidStateAbove",
                "(Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;)"
                        + "Lnet/minecraft/world/level/material/FluidState;", false));
        replaceRange(fluidHeight, code[match], code[match + 3], replacement);
        return true;
    }

    private static boolean patchFluidRenderScratchPos(MethodNode render) {
        BytecodeInstructions body = BytecodeInstructions.of(render);
        AbstractInsnNode[] code = body.code();
        int match = -1;
        for (int i = 0; i <= code.length - 3; i++) {
            if (body.matches(i, List.of(
                    node -> node instanceof TypeInsnNode t && t.getOpcode() == NEW && MUTABLE_POS_INTERNAL.equals(t.desc),
                    node -> node.getOpcode() == DUP,
                    member(INVOKESPECIAL, MUTABLE_POS_INTERNAL, "<init>", "()V")))) {
                if (match >= 0) {
                    return false;
                }
                match = i;
            }
        }
        if (match < 0) {
            return false;
        }
        InsnList replacement = new InsnList();
        replacement.add(new MethodInsnNode(INVOKESTATIC, COMPAT_INTERNAL, "borrowFluidScratchPos",
                "()L" + MUTABLE_POS_INTERNAL + ";", false));
        replaceRange(render, code[match], code[match + 2], replacement);
        return true;
    }

    private static boolean patchFluidRenderGetFlow(MethodNode render) {
        BytecodeInstructions body = BytecodeInstructions.of(render);
        AbstractInsnNode[] code = body.code();
        int match = -1;
        for (int i = 0; i < code.length; i++) {
            if (member(INVOKEVIRTUAL, "net/minecraft/world/level/material/FluidState", "m_76179_",
                    "(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)"
                            + "Lnet/minecraft/world/phys/Vec3;").test(code[i])) {
                if (match >= 0) {
                    return false;
                }
                match = i;
            }
        }
        if (match < 0) {
            return false;
        }
        render.instructions.set(code[match], new MethodInsnNode(INVOKESTATIC, COMPAT_INTERNAL, "getFluidFlow",
                "(Lnet/minecraft/world/level/material/FluidState;Lnet/minecraft/world/level/BlockGetter;"
                        + "Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/Vec3;", false));
        return true;
    }

    private static boolean patchFluidRenderBackwardUpFace(MethodNode render) {
        BytecodeInstructions body = BytecodeInstructions.of(render);
        AbstractInsnNode[] code = body.code();
        int match = -1;
        for (int i = 0; i < code.length; i++) {
            if (member(INVOKEVIRTUAL, "net/minecraft/world/level/material/FluidState", "m_76171_",
                    "(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Z").test(code[i])) {
                if (match >= 0) {
                    return false;
                }
                match = i;
            }
        }
        if (match < 0) {
            return false;
        }
        render.instructions.set(code[match], new MethodInsnNode(INVOKESTATIC, COMPAT_INTERNAL,
                "shouldRenderBackwardUpFace",
                "(Lnet/minecraft/world/level/material/FluidState;Lnet/minecraft/world/level/BlockGetter;"
                        + "Lnet/minecraft/core/BlockPos;)Z", false));
        return true;
    }

    private static boolean patchMeshingVisGraphBorrow(MethodNode execute) {
        BytecodeInstructions body = BytecodeInstructions.of(execute);
        AbstractInsnNode[] code = body.code();
        int match = -1;
        for (int i = 0; i <= code.length - 3; i++) {
            if (body.matches(i, List.of(
                    node -> node instanceof TypeInsnNode t && t.getOpcode() == NEW && VIS_GRAPH_INTERNAL.equals(t.desc),
                    node -> node.getOpcode() == DUP,
                    member(INVOKESPECIAL, VIS_GRAPH_INTERNAL, "<init>", "()V")))) {
                if (match >= 0) {
                    return false;
                }
                match = i;
            }
        }
        if (match < 0) {
            return false;
        }
        InsnList replacement = new InsnList();
        replacement.add(new MethodInsnNode(INVOKESTATIC, COMPAT_INTERNAL, "borrowVisGraph",
                "()L" + VIS_GRAPH_INTERNAL + ";", false));
        replaceRange(execute, code[match], code[match + 2], replacement);
        return true;
    }

    private static boolean matchesOriginalVisGraphResolve(MethodNode resolve) {
        if ((resolve.access & (ACC_STATIC | ACC_ABSTRACT | ACC_NATIVE)) != 0) {
            return false;
        }
        if (resolve.tryCatchBlocks != null && !resolve.tryCatchBlocks.isEmpty()) {
            return false;
        }
        boolean hasNewSet = false;
        boolean hasFloodCall = false;
        boolean hasEdgesRead = false;
        boolean hasEmptyRead = false;
        for (AbstractInsnNode n : resolve.instructions) {
            if (n instanceof TypeInsnNode t && t.getOpcode() == NEW && VISIBILITY_SET_INTERNAL.equals(t.desc)) {
                hasNewSet = true;
            } else if (member(INVOKEVIRTUAL, VIS_GRAPH_INTERNAL, "m_112959_", "(I)Ljava/util/Set;").test(n)) {
                hasFloodCall = true;
            } else if (member(GETSTATIC, VIS_GRAPH_INTERNAL, "f_112954_", "[I").test(n)) {
                hasEdgesRead = true;
            } else if (member(GETFIELD, VIS_GRAPH_INTERNAL, "f_112955_", "I").test(n)) {
                hasEmptyRead = true;
            }
        }
        return hasNewSet && hasFloodCall && hasEdgesRead && hasEmptyRead;
    }

    private static void replaceRange(MethodNode method, AbstractInsnNode first, AbstractInsnNode last,
                                     InsnList replacement) {
        method.instructions.insertBefore(first, replacement);
        for (AbstractInsnNode node = first; ; ) {
            AbstractInsnNode next = node.getNext();
            if (node.getOpcode() >= 0 || node instanceof FrameNode) {
                method.instructions.remove(node);
            }
            if (node == last) {
                return;
            }
            node = next;
        }
    }

    private static MethodNode findMethod(ClassNode owner, String name, String desc) {
        if (owner.methods == null) {
            return null;
        }
        for (MethodNode method : owner.methods) {
            if (name.equals(method.name) && desc.equals(method.desc)) {
                return method;
            }
        }
        return null;
    }
}
