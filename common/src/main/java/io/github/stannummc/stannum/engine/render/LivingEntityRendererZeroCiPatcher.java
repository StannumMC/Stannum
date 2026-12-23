package io.github.stannummc.stannum.engine.render;

import io.github.stannummc.stannum.compat.OptimizationWarnings;
import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.IincInsnNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.List;
import java.util.function.Predicate;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;
import static org.objectweb.asm.Opcodes.*;

/**
 * ASM {@code postApply} patcher eliminating provably-unused non-cancellable {@code CallbackInfo}
 * allocations inside {@code LivingEntityRenderer.m_7392_} ({@code render}, including the per-layer
 * {@code RenderLayer} loop around line 130–146) and {@code m_7523_} ({@code setupRotations}).
 *
 * <p>In the Stannum 1.6.8 modpack, ETF ({@code etf$markFeatures}, {@code etf$markFeaturesLoopEnd},
 * {@code etf$markFeaturesEnd}), EMF ({@code emf$Animate}, {@code emf$grabEntity},
 * {@code emf$eachFeatureLoop}), Citadel ({@code citadel_render_*}, {@code citadel_setupRotations}),
 * {@code a_belated_gift} ({@code afop$captureEntity}), and {@code immersive_aircraft} inject
 * non-cancellable {@code @Inject} callbacks whose {@code CallbackInfo} parameter is never read,
 * costing {@code 18–63.5 MiB} of Render-thread allocation pressure per profile run.
 *
 * <p>Safety invariants:
 * <ul>
 *   <li>Only matches strictly non-cancellable {@code new CallbackInfo(String, false)} ({@code ICONST_0}).</li>
 *   <li>Handles both inline-on-stack (with optional {@code LocalCapture} loads) and stored-local
 *       ({@code ASTORE ciSlot}) forms emitted by Mixin 0.8.5 {@code CallbackInjector}.</li>
 *   <li>Proves on the actual merged {@code ClassNode} that every receiving handler is non-overridable
 *       and NEVER reads or writes its {@code CallbackInfo} local variable slot.</li>
 *   <li>Replaces the 5 allocation instructions with a single {@code ACONST_NULL}, leaving handler
 *       signatures, handler bodies (zero conflict with {@code EmfEtfCachePatcher}), local slots,
 *       and all {@code StackMapTable} frames 100% intact.</li>
 * </ul>
 *
 * <p>Kill-switch: {@code -Dstannum.livingEntityRendererZeroCi=false}.
 */
public final class LivingEntityRendererZeroCiPatcher {
    public static final String PROPERTY = "stannum.livingEntityRendererZeroCi";
    public static final boolean ENABLED = Boolean.parseBoolean(System.getProperty(PROPERTY, "true"));

    public static final String TARGET = "net.minecraft.client.renderer.entity.LivingEntityRenderer";
    public static final String RENDER_NAME = "m_7392_";
    public static final String RENDER_DESC =
            "(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;"
                    + "Lnet/minecraft/client/renderer/MultiBufferSource;I)V";
    public static final String SETUP_ROTATIONS_NAME = "m_7523_";
    public static final String SETUP_ROTATIONS_DESC =
            "(Lnet/minecraft/world/entity/LivingEntity;Lcom/mojang/blaze3d/vertex/PoseStack;FFF)V";

    private static final String[] KNOWN_MOD_MIXINS = {
            "traben.entity_texture_features.mixin.entity.renderer.MixinLivingEntityRenderer",
            "traben.entity_model_features.mixin.rendering.MixinLivingEntityRenderer",
            "com.github.alexthe666.citadel.mixin.client.LivingEntityRendererMixin",
            "cn.star.afop.mixin.minecraft.client.LivingEntityRendererAlexsMobsMixin",
            "immersive_aircraft.mixin.client.LivingEntityRendererMixin"
    };

    private static final String TARGET_INTERNAL = TARGET.replace('.', '/');
    private static final String CI_INTERNAL =
            "org/spongepowered/asm/mixin/injection/callback/CallbackInfo";
    private static final String CI_DESC = "L" + CI_INTERNAL + ";";

    private static final List<Predicate<AbstractInsnNode>> NON_CANCELLABLE_CI_ALLOC = List.of(
            node -> node instanceof TypeInsnNode type && type.getOpcode() == NEW && CI_INTERNAL.equals(type.desc),
            opcode(DUP),
            node -> node instanceof LdcInsnNode ldc && ldc.cst instanceof String,
            opcode(ICONST_0),
            member(INVOKESPECIAL, CI_INTERNAL, "<init>", "(Ljava/lang/String;Z)V"));

    private LivingEntityRendererZeroCiPatcher() {}

    public static boolean matches(BytecodeProbe probe) {
        boolean hasTarget = probe.hasMethod(TARGET, RENDER_NAME, RENDER_DESC)
                || probe.hasMethod(TARGET, SETUP_ROTATIONS_NAME, SETUP_ROTATIONS_DESC);
        if (!hasTarget) {
            return false;
        }
        for (String mixinClass : KNOWN_MOD_MIXINS) {
            if (probe.hasClass(mixinClass)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Replaces every provably-unused non-cancellable {@code new CallbackInfo(String, false)} inside
     * {@code LivingEntityRenderer.m_7392_} and {@code m_7523_} with {@code ACONST_NULL}.
     *
     * @return number of {@code CallbackInfo} allocations eliminated.
     */
    public static int patch(ClassNode target) {
        try {
            if (target == null || !TARGET_INTERNAL.equals(target.name) || !ENABLED) {
                return 0;
            }
            int stripped = 0;
            MethodNode render = findMethod(target, RENDER_NAME, RENDER_DESC);
            if (render != null) {
                stripped += stripUnusedCallbackInfos(target, render);
            }
            MethodNode setupRotations = findMethod(target, SETUP_ROTATIONS_NAME, SETUP_ROTATIONS_DESC);
            if (setupRotations != null) {
                stripped += stripUnusedCallbackInfos(target, setupRotations);
            }
            return stripped;
        } catch (Throwable failure) {
            OptimizationWarnings.fallback("LivingEntityRendererZeroCiPatcher", TARGET, failure);
            return 0;
        }
    }

    private static int stripUnusedCallbackInfos(ClassNode owner, MethodNode method) {
        int stripped = 0;
        while (stripOneUnusedCallbackInfo(owner, method)) {
            stripped++;
        }
        return stripped;
    }

    private static boolean stripOneUnusedCallbackInfo(ClassNode owner, MethodNode method) {
        BytecodeInstructions body = BytecodeInstructions.of(method);
        AbstractInsnNode[] code = body.code();

        for (int i = 0; i <= code.length - 6; i++) {
            if (!body.matches(i, NON_CANCELLABLE_CI_ALLOC)) {
                continue;
            }
            // Alloc sequence itself must not be split by any branch target.
            int nextBoundary = body.boundaries().nextSetBit(i + 1);
            if (nextBoundary >= 0 && nextBoundary <= i + 4) {
                continue;
            }

            boolean safe;
            if (i + 5 < code.length
                    && (nextBoundary < 0 || nextBoundary > i + 5)
                    && code[i + 5] instanceof VarInsnNode store
                    && store.getOpcode() == ASTORE) {
                // Case B: stored into a local slot (shared or single-use CallbackInfo variable).
                safe = isStoredCiLocalUnused(owner, body, code, i, store.var);
            } else {
                // Case A: inline on operand stack, passed directly (with optional LocalCapture loads) to a handler.
                safe = isTopStackValuePassedOnlyToUnusedCiHandler(owner, body, code, i + 5);
            }

            if (!safe) {
                continue;
            }

            // Replace the 5-insn allocation with ACONST_NULL, preserving stack depth, types, and all FrameNodes.
            method.instructions.set(code[i], new InsnNode(ACONST_NULL));
            for (int k = 1; k <= 4; k++) {
                method.instructions.remove(code[i + k]);
            }
            return true;
        }
        return false;
    }

    /**
     * Verifies that {@code ciSlot} is ONLY ever written by {@code ACONST_NULL} or non-cancellable
     * {@code CallbackInfo} allocations, and every {@code ALOAD ciSlot} is either a lazy null-check
     * ({@code IFNONNULL}) or passed directly to a verified unused-CI handler on {@code owner}.
     */
    private static boolean isStoredCiLocalUnused(ClassNode owner, BytecodeInstructions body,
                                                 AbstractInsnNode[] code, int allocStart, int ciSlot) {
        int loadCount = 0;
        for (int k = 0; k < code.length; k++) {
            AbstractInsnNode n = code[k];
            if (n instanceof IincInsnNode inc && inc.var == ciSlot) {
                return false;
            }
            if (!(n instanceof VarInsnNode v) || v.var != ciSlot) {
                continue;
            }
            int op = v.getOpcode();
            if (op == ASTORE) {
                if (k == allocStart + 5) {
                    continue;
                }
                if (k >= 1 && code[k - 1].getOpcode() == ACONST_NULL) {
                    continue;
                }
                if (k >= 5 && body.matches(k - 5, NON_CANCELLABLE_CI_ALLOC)) {
                    continue;
                }
                return false;
            }
            if (op != ALOAD) {
                return false;
            }
            loadCount++;
            // Allow lazy Mixin null-check: ALOAD ciSlot; IFNONNULL <label>
            if (k + 1 < code.length
                    && !body.boundaries().get(k + 1)
                    && code[k + 1] instanceof JumpInsnNode jump
                    && jump.getOpcode() == IFNONNULL) {
                continue;
            }
            if (!isTopStackValuePassedOnlyToUnusedCiHandler(owner, body, code, k + 1)) {
                return false;
            }
        }
        return loadCount > 0;
    }

    /**
     * Traces the single reference value on top of the operand stack starting at {@code startIdx}
     * within the same basic block, allowing only pure stack-push instructions (such as Mixin
     * {@code LocalCapture} loads) before a direct call to a non-overridable {@code owner} handler
     * whose {@code CallbackInfo} parameter slot is provably never accessed.
     */
    private static boolean isTopStackValuePassedOnlyToUnusedCiHandler(ClassNode owner, BytecodeInstructions body,
                                                                      AbstractInsnNode[] code, int startIdx) {
        int wordsAbove = 0;
        for (int k = startIdx; k < code.length; k++) {
            if (body.boundaries().get(k)) {
                return false;
            }
            AbstractInsnNode n = code[k];
            int op = n.getOpcode();
            if (n instanceof MethodInsnNode call) {
                if (!owner.name.equals(call.owner)
                        || (op != INVOKEVIRTUAL && op != INVOKESPECIAL && op != INVOKESTATIC)) {
                    return false;
                }
                Type[] args = Type.getArgumentTypes(call.desc);
                int trailingWords = 0;
                for (int a = args.length - 1; a >= 0; a--) {
                    if (trailingWords == wordsAbove) {
                        if (!CI_DESC.equals(args[a].getDescriptor())) {
                            return false;
                        }
                        MethodNode handler = findMethod(owner, call.name, call.desc);
                        return handler != null
                                && isNonOverridableMixinHandler(call, handler)
                                && isParameterUnused(handler, args, a);
                    }
                    trailingWords += args[a].getSize();
                    if (trailingWords > wordsAbove) {
                        return false;
                    }
                }
                return false;
            }

            // Allow only pure argument-loading instructions for captured locals after CallbackInfo.
            int delta = purePushWordDelta(n, wordsAbove);
            if (delta < 0) {
                return false;
            }
            wordsAbove += delta;
            if (wordsAbove > 32) {
                return false;
            }
        }
        return false;
    }

    /**
     * Returns the net stack-word delta above the tracked {@code CallbackInfo} slot for pure
     * argument-loading instructions, or {@code -1} if the instruction could consume or alias
     * the {@code CallbackInfo} slot or alter control flow.
     */
    private static int purePushWordDelta(AbstractInsnNode node, int wordsAbove) {
        int op = node.getOpcode();
        if (op == ILOAD || op == FLOAD || op == ALOAD
                || op == ACONST_NULL
                || (op >= ICONST_M1 && op <= ICONST_5)
                || op == FCONST_0 || op == FCONST_1 || op == FCONST_2
                || op == BIPUSH || op == SIPUSH) {
            return 1;
        }
        if (op == LLOAD || op == DLOAD
                || op == LCONST_0 || op == LCONST_1
                || op == DCONST_0 || op == DCONST_1) {
            return 2;
        }
        if (node instanceof LdcInsnNode ldc) {
            return (ldc.cst instanceof Long || ldc.cst instanceof Double) ? 2 : 1;
        }
        if (node instanceof FieldInsnNode field) {
            int fieldSize = Type.getType(field.desc).getSize();
            if (op == GETSTATIC) {
                return fieldSize;
            }
            if (op == GETFIELD && wordsAbove >= 1) {
                // Consumes the receiver pushed above CallbackInfo and pushes fieldSize words.
                return fieldSize - 1;
            }
        }
        return -1;
    }

    private static boolean isNonOverridableMixinHandler(MethodInsnNode call, MethodNode handler) {
        if ((handler.access & (ACC_ABSTRACT | ACC_NATIVE)) != 0) {
            return false;
        }
        if (call.getOpcode() == INVOKESTATIC || call.getOpcode() == INVOKESPECIAL) {
            return true;
        }
        if ((handler.access & (ACC_PRIVATE | ACC_FINAL | ACC_STATIC)) != 0) {
            return true;
        }
        // Mixin-merged @Inject handlers are uniquely prefixed (handler$...) and tagged @MixinMerged.
        return BytecodeInstructions.mergedOwner(handler) != null || call.name.startsWith("handler$");
    }

    private static boolean isParameterUnused(MethodNode handler, Type[] args, int paramIndex) {
        int ciSlot = (handler.access & ACC_STATIC) != 0 ? 0 : 1;
        for (int p = 0; p < paramIndex; p++) {
            ciSlot += args[p].getSize();
        }
        for (AbstractInsnNode node = handler.instructions.getFirst(); node != null; node = node.getNext()) {
            if (node instanceof VarInsnNode var && var.var == ciSlot) {
                return false;
            }
            if (node instanceof IincInsnNode inc && inc.var == ciSlot) {
                return false;
            }
        }
        return true;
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
