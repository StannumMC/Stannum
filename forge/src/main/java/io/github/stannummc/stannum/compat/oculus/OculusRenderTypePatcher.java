package io.github.stannummc.stannum.compat.oculus;

import io.github.stannummc.stannum.compat.OptimizationWarnings;
import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.IincInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.LookupSwitchInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TableSwitchInsnNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.List;
import java.util.function.Predicate;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;
import static org.objectweb.asm.Opcodes.*;

/**
 * ASM {@code postApply} patcher accelerating Oculus/Mekalus per-block render-type override lookups
 * in Embeddium's {@code ChunkBuilderMeshingTask} ({@code oculus$overrideRenderTypes}) and
 * {@code ItemBlockRenderTypes.getRenderLayers} ({@code iris$setCustomRenderType} + {@code BLOCK_RENDER_TYPES}).
 */
public final class OculusRenderTypePatcher {
    public static final String MESHING_TASK =
            "me.jellysquid.mods.sodium.client.render.chunk.compile.tasks.ChunkBuilderMeshingTask";
    public static final String ITEM_BLOCK_RENDER_TYPES =
            "net.minecraft.client.renderer.ItemBlockRenderTypes";
    public static final String WORLD_RENDERING_SETTINGS =
            "net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings";

    private static final String MESHING_INTERNAL = MESHING_TASK.replace('.', '/');
    private static final String IBRT_INTERNAL = ITEM_BLOCK_RENDER_TYPES.replace('.', '/');
    private static final String SETTINGS_INTERNAL = WORLD_RENDERING_SETTINGS.replace('.', '/');
    private static final String OCULUS_MESHING_MIXIN =
            "net.irisshaders.iris.compat.sodium.mixin.shader_overrides.MixinChunkBuilderMeshingTask";
    private static final String OCULUS_IBRT_MIXIN =
            "net.irisshaders.iris.mixin.MixinItemBlockRenderTypes";

    private static final String BLOCK_STATE_INTERNAL = "net/minecraft/world/level/block/state/BlockState";
    private static final String BLOCK_STATE_BASE_INTERNAL =
            "net/minecraft/world/level/block/state/BlockBehaviour$BlockStateBase";
    private static final String BLOCK_INTERNAL = "net/minecraft/world/level/block/Block";
    private static final String RENDER_TYPE_SET_INTERNAL = "net/minecraftforge/client/ChunkRenderTypeSet";
    private static final String RENDER_TYPE_SET_DESC = "L" + RENDER_TYPE_SET_INTERNAL + ";";
    private static final String BLOCK_STATE_DESC = "L" + BLOCK_STATE_INTERNAL + ";";
    private static final String BLOCK_DESC = "L" + BLOCK_INTERNAL + ";";
    private static final String FORGE_REGISTRIES_INTERNAL = "net/minecraftforge/registries/ForgeRegistries";
    private static final String IFORGE_REGISTRY_INTERNAL = "net/minecraftforge/registries/IForgeRegistry";
    private static final String HOLDER_REF_DESC = "Lnet/minecraft/core/Holder$Reference;";
    private static final String BAKED_MODEL_INTERNAL = "net/minecraft/client/resources/model/BakedModel";
    private static final String CACHE_INTERNAL = "io/github/stannummc/stannum/compat/oculus/OculusRenderTypeCache";
    private static final String CI_INTERNAL = "org/spongepowered/asm/mixin/injection/callback/CallbackInfo";
    private static final String CIR_INTERNAL = CI_INTERNAL + "Returnable";

    private static final String OVERRIDE_REDIRECT_DESC =
            "(L" + BAKED_MODEL_INTERNAL + ";" + BLOCK_STATE_DESC
                    + "Lnet/minecraft/util/RandomSource;Lnet/minecraftforge/client/model/data/ModelData;)"
                    + RENDER_TYPE_SET_DESC;
    private static final String GET_RENDER_LAYERS_DESC = "(" + BLOCK_STATE_DESC + ")" + RENDER_TYPE_SET_DESC;
    private static final String IBRT_HANDLER_DESC = "(" + BLOCK_STATE_DESC + "L" + CIR_INTERNAL + ";)V";
    private static final String SET_RENDER_LAYER_DESC = "(" + BLOCK_DESC + RENDER_TYPE_SET_DESC + ")V";

    private static final List<Predicate<AbstractInsnNode>> CIR_ALLOCATION = List.of(
            node -> node instanceof TypeInsnNode type && node.getOpcode() == NEW && CIR_INTERNAL.equals(type.desc),
            opcode(DUP),
            node -> node instanceof LdcInsnNode ldc && ldc.cst instanceof String,
            opcode(ICONST_1),
            member(INVOKESPECIAL, CIR_INTERNAL, "<init>", "(Ljava/lang/String;Z)V"));

    private static final Predicate<AbstractInsnNode> CIR_CANCELLED =
            member(INVOKEVIRTUAL, CI_INTERNAL, "isCancelled", "()Z")
                    .or(member(INVOKEVIRTUAL, CIR_INTERNAL, "isCancelled", "()Z"));
    private static final Predicate<AbstractInsnNode> CIR_RETURN_VALUE =
            member(INVOKEVIRTUAL, CIR_INTERNAL, "getReturnValue", "()Ljava/lang/Object;");

    private record StaticHeadMatch(AbstractInsnNode first, AbstractInsnNode last, LabelNode resume, MethodNode handler) {}

    private OculusRenderTypePatcher() {}

    public static boolean matchesWorldSettings(BytecodeProbe probe) {
        return probe.hasField(WORLD_RENDERING_SETTINGS, "INSTANCE", "L" + SETTINGS_INTERNAL + ";")
                && probe.hasField(WORLD_RENDERING_SETTINGS, "blockTypeIds", "Ljava/util/Map;")
                && probe.hasMethod(WORLD_RENDERING_SETTINGS, "getBlockTypeIds", "()Ljava/util/Map;")
                && probe.hasMethod(WORLD_RENDERING_SETTINGS, "setBlockTypeIds", "(Ljava/util/Map;)V");
    }

    public static boolean matchesMeshingTask(BytecodeProbe probe) {
        return matchesWorldSettings(probe)
                && probe.hasClass(MESHING_TASK)
                && probe.resolveMethod(OCULUS_MESHING_MIXIN, "oculus$overrideRenderTypes", OVERRIDE_REDIRECT_DESC,
                        OculusRenderTypePatcher::matchesOculusMeshingRedirectBody) != null;
    }

    public static boolean matchesItemBlockRenderTypes(BytecodeProbe probe) {
        return matchesWorldSettings(probe)
                && probe.hasField(ITEM_BLOCK_RENDER_TYPES, "BLOCK_RENDER_TYPES", "Ljava/util/Map;")
                && probe.hasMethod(ITEM_BLOCK_RENDER_TYPES, "getRenderLayers", GET_RENDER_LAYERS_DESC)
                && probe.hasMethod(ITEM_BLOCK_RENDER_TYPES, "setRenderLayer", SET_RENDER_LAYER_DESC)
                && probe.resolveMethod(OCULUS_IBRT_MIXIN, "iris$setCustomRenderType", IBRT_HANDLER_DESC,
                        OculusRenderTypePatcher::matchesOculusIbrtHandlerBody) != null;
    }

    public static boolean patchMeshingTask(ClassNode target) {
        try {
            if (target == null
                    || !MESHING_INTERNAL.equals(target.name)
                    || !Boolean.parseBoolean(System.getProperty(OculusRenderTypeCache.PROPERTY, "true"))) {
                return false;
            }
            for (MethodNode method : target.methods) {
                if (!OVERRIDE_REDIRECT_DESC.equals(method.desc)) {
                    continue;
                }
                String mergedOwner = BytecodeInstructions.mergedOwner(method);
                boolean isOculusRedirect = OCULUS_MESHING_MIXIN.equals(mergedOwner)
                        || (mergedOwner == null && method.name.endsWith("$oculus$overrideRenderTypes"));
                if (!isOculusRedirect || !matchesOculusMeshingRedirectBody(method)) {
                    continue;
                }
                var body = BytecodeInstructions.of(method);
                AbstractInsnNode[] code = body.code();
                LabelNode fallback = new LabelNode();
                InsnList replacement = new InsnList();
                replacement.add(new VarInsnNode(ALOAD, 2));
                replacement.add(new MethodInsnNode(INVOKEVIRTUAL, BLOCK_STATE_INTERNAL, "m_60734_",
                        "()" + BLOCK_DESC, false));
                replacement.add(new MethodInsnNode(INVOKESTATIC, CACHE_INTERNAL, "lookupOverride",
                        "(" + BLOCK_DESC + ")" + RENDER_TYPE_SET_DESC, false));
                replacement.add(new InsnNode(DUP));
                replacement.add(new JumpInsnNode(IFNULL, fallback));
                replacement.add(new InsnNode(ARETURN));
                replacement.add(fallback);
                replacement.add(new InsnNode(POP));
                replaceRange(method, code[0], code[16], replacement);
                method.maxStack = Math.max(method.maxStack, 5);
                return true;
            }
            return false;
        } catch (Throwable failure) {
            OptimizationWarnings.fallback("oculus:RenderTypeMeshingPatcher",
                    target == null ? MESHING_TASK : target.name, failure);
            return false;
        }
    }

    public static boolean patchItemBlockRenderTypes(ClassNode target) {
        try {
            if (target == null
                    || !IBRT_INTERNAL.equals(target.name)
                    || !Boolean.parseBoolean(System.getProperty(OculusRenderTypeCache.PROPERTY, "true"))) {
                return false;
            }
            MethodNode getRenderLayers = null;
            for (MethodNode method : target.methods) {
                if ("getRenderLayers".equals(method.name) && GET_RENDER_LAYERS_DESC.equals(method.desc)) {
                    getRenderLayers = method;
                    break;
                }
            }
            if (getRenderLayers == null) {
                return false;
            }
            boolean patchedOverride = false;
            try {
                patchedOverride = patchIbrtOculusHead(target, getRenderLayers);
            } catch (Throwable failure) {
                OptimizationWarnings.fallback("oculus:RenderTypeIbrtHeadPatcher", target.name, failure);
            }
            boolean patchedVanilla = false;
            if (Boolean.parseBoolean(System.getProperty(OculusRenderTypeCache.VANILLA_LAYERS_PROPERTY, "true"))) {
                try {
                    patchedVanilla = patchIbrtVanillaLookup(getRenderLayers);
                } catch (Throwable failure) {
                    OptimizationWarnings.fallback("oculus:RenderTypeIbrtVanillaPatcher", target.name, failure);
                }
            }
            return patchedOverride || patchedVanilla;
        } catch (Throwable failure) {
            OptimizationWarnings.fallback("oculus:RenderTypeIbrtPatcher",
                    target == null ? ITEM_BLOCK_RENDER_TYPES : target.name, failure);
            return false;
        }
    }

    private static boolean patchIbrtOculusHead(ClassNode owner, MethodNode target) {
        StaticHeadMatch match = findUniqueStaticHead(owner, target, (call, handler) -> {
            String merged = BytecodeInstructions.mergedOwner(handler);
            boolean belongs = merged == null
                    ? call.name.endsWith("$iris$setCustomRenderType")
                    : OCULUS_IBRT_MIXIN.equals(merged);
            return belongs && matchesOculusIbrtHandlerBody(handler);
        });
        if (match == null) {
            return false;
        }
        LabelNode popAndResume = new LabelNode();
        InsnList replacement = new InsnList();
        replacement.add(new VarInsnNode(ALOAD, 0));
        replacement.add(new MethodInsnNode(INVOKEVIRTUAL, BLOCK_STATE_INTERNAL, "m_60734_",
                "()" + BLOCK_DESC, false));
        replacement.add(new MethodInsnNode(INVOKESTATIC, CACHE_INTERNAL, "lookupOverride",
                "(" + BLOCK_DESC + ")" + RENDER_TYPE_SET_DESC, false));
        replacement.add(new InsnNode(DUP));
        replacement.add(new JumpInsnNode(IFNULL, popAndResume));
        replacement.add(new InsnNode(ARETURN));
        replacement.add(popAndResume);
        replacement.add(new InsnNode(POP));
        replaceRange(target, match.first(), match.last(), replacement);
        target.maxStack = Math.max(target.maxStack, 3);
        return true;
    }

    private static boolean patchIbrtVanillaLookup(MethodNode target) {
        var body = BytecodeInstructions.of(target);
        AbstractInsnNode[] code = body.code();
        int found = -1;
        int blockLocal = -1;
        for (int i = 0; i + 5 < code.length; i++) {
            if (!member(GETSTATIC, IBRT_INTERNAL, "BLOCK_RENDER_TYPES", "Ljava/util/Map;").test(code[i])
                    || !member(GETSTATIC, FORGE_REGISTRIES_INTERNAL, "BLOCKS",
                    "L" + IFORGE_REGISTRY_INTERNAL + ";").test(code[i + 1])
                    || !(code[i + 2] instanceof VarInsnNode load) || load.getOpcode() != ALOAD
                    || !member(INVOKEINTERFACE, IFORGE_REGISTRY_INTERNAL, "getDelegateOrThrow",
                    "(Ljava/lang/Object;)" + HOLDER_REF_DESC).test(code[i + 3])
                    || !member(INVOKEINTERFACE, "java/util/Map", "get",
                    "(Ljava/lang/Object;)Ljava/lang/Object;").test(code[i + 4])
                    || !(code[i + 5] instanceof TypeInsnNode cast) || cast.getOpcode() != CHECKCAST
                    || !RENDER_TYPE_SET_INTERNAL.equals(cast.desc)) {
                continue;
            }
            if (found >= 0) {
                return false;
            }
            found = i;
            blockLocal = load.var;
        }
        if (found < 0) {
            return false;
        }
        InsnList replacement = new InsnList();
        replacement.add(new VarInsnNode(ALOAD, blockLocal));
        replacement.add(new FieldInsnNode(GETSTATIC, IBRT_INTERNAL, "BLOCK_RENDER_TYPES", "Ljava/util/Map;"));
        replacement.add(new MethodInsnNode(INVOKESTATIC, CACHE_INTERNAL, "lookupBlockRenderTypes",
                "(" + BLOCK_DESC + "Ljava/util/Map;)" + RENDER_TYPE_SET_DESC, false));
        replaceRange(target, code[found], code[found + 5], replacement);
        target.maxStack = Math.max(target.maxStack, 3);
        return true;
    }

    private static boolean matchesOculusMeshingRedirectBody(MethodNode method) {
        if ((method.access & ACC_STATIC) != 0) {
            return false;
        }
        var body = BytecodeInstructions.of(method);
        AbstractInsnNode[] code = body.code();
        if (code.length != 23) {
            return false;
        }
        if (!(code[2] instanceof VarInsnNode mapStore) || mapStore.getOpcode() != ASTORE
                || !(code[12] instanceof VarInsnNode typeStore) || typeStore.getOpcode() != ASTORE) {
            return false;
        }
        int mapSlot = mapStore.var;
        int typeSlot = typeStore.var;
        return body.matches(0, List.of(
                member(GETSTATIC, SETTINGS_INTERNAL, "INSTANCE", "L" + SETTINGS_INTERNAL + ";"),
                member(INVOKEVIRTUAL, SETTINGS_INTERNAL, "getBlockTypeIds", "()Ljava/util/Map;"),
                local(ASTORE, mapSlot),
                local(ALOAD, mapSlot),
                opcode(IFNULL)))
                && body.jumpsTo(4, 17)
                && body.matches(5, List.of(
                local(ALOAD, mapSlot),
                member(GETSTATIC, FORGE_REGISTRIES_INTERNAL, "BLOCKS", "L" + IFORGE_REGISTRY_INTERNAL + ";"),
                local(ALOAD, 2),
                OculusRenderTypePatcher::isGetBlockCall,
                member(INVOKEINTERFACE, IFORGE_REGISTRY_INTERNAL, "getDelegateOrThrow",
                        "(Ljava/lang/Object;)" + HOLDER_REF_DESC),
                member(INVOKEINTERFACE, "java/util/Map", "get", "(Ljava/lang/Object;)Ljava/lang/Object;"),
                node -> node instanceof TypeInsnNode cast && cast.getOpcode() == CHECKCAST
                        && RENDER_TYPE_SET_INTERNAL.equals(cast.desc),
                local(ASTORE, typeSlot),
                local(ALOAD, typeSlot),
                opcode(IFNULL)))
                && body.jumpsTo(14, 17)
                && body.matches(15, List.of(
                local(ALOAD, typeSlot),
                opcode(ARETURN)))
                && body.matches(17, List.of(
                local(ALOAD, 1),
                local(ALOAD, 2),
                local(ALOAD, 3),
                local(ALOAD, 4),
                member(INVOKEINTERFACE, BAKED_MODEL_INTERNAL, "getRenderTypes",
                        "(" + BLOCK_STATE_DESC
                                + "Lnet/minecraft/util/RandomSource;Lnet/minecraftforge/client/model/data/ModelData;)"
                                + RENDER_TYPE_SET_DESC),
                opcode(ARETURN)));
    }

    private static boolean matchesOculusIbrtHandlerBody(MethodNode method) {
        if ((method.access & ACC_STATIC) == 0 || !IBRT_HANDLER_DESC.equals(method.desc)) {
            return false;
        }
        var body = BytecodeInstructions.of(method);
        AbstractInsnNode[] code = body.code();
        if (code.length != 19) {
            return false;
        }
        if (!(code[2] instanceof VarInsnNode mapStore) || mapStore.getOpcode() != ASTORE
                || !(code[12] instanceof VarInsnNode typeStore) || typeStore.getOpcode() != ASTORE) {
            return false;
        }
        int mapSlot = mapStore.var;
        int typeSlot = typeStore.var;
        return body.matches(0, List.of(
                member(GETSTATIC, SETTINGS_INTERNAL, "INSTANCE", "L" + SETTINGS_INTERNAL + ";"),
                member(INVOKEVIRTUAL, SETTINGS_INTERNAL, "getBlockTypeIds", "()Ljava/util/Map;"),
                local(ASTORE, mapSlot),
                local(ALOAD, mapSlot),
                opcode(IFNULL)))
                && body.jumpsTo(4, 18)
                && body.matches(5, List.of(
                local(ALOAD, mapSlot),
                member(GETSTATIC, FORGE_REGISTRIES_INTERNAL, "BLOCKS", "L" + IFORGE_REGISTRY_INTERNAL + ";"),
                local(ALOAD, 0),
                OculusRenderTypePatcher::isGetBlockCall,
                member(INVOKEINTERFACE, IFORGE_REGISTRY_INTERNAL, "getDelegateOrThrow",
                        "(Ljava/lang/Object;)" + HOLDER_REF_DESC),
                member(INVOKEINTERFACE, "java/util/Map", "get", "(Ljava/lang/Object;)Ljava/lang/Object;"),
                node -> node instanceof TypeInsnNode cast && cast.getOpcode() == CHECKCAST
                        && RENDER_TYPE_SET_INTERNAL.equals(cast.desc),
                local(ASTORE, typeSlot),
                local(ALOAD, typeSlot),
                opcode(IFNULL)))
                && body.jumpsTo(14, 18)
                && body.matches(15, List.of(
                local(ALOAD, 1),
                local(ALOAD, typeSlot),
                member(INVOKEVIRTUAL, CIR_INTERNAL, "setReturnValue", "(Ljava/lang/Object;)V")))
                && body.matches(18, List.of(opcode(RETURN)));
    }

    private static StaticHeadMatch findUniqueStaticHead(
            ClassNode owner, MethodNode target,
            java.util.function.BiPredicate<MethodInsnNode, MethodNode> accepts) {
        if ((target.access & ACC_STATIC) == 0) {
            return null;
        }
        BytecodeInstructions body = BytecodeInstructions.of(target);
        AbstractInsnNode[] code = body.code();
        StaticHeadMatch result = null;
        int cursor = 0;
        while (cursor < code.length) {
            int end = parseStaticOneArgHead(body, owner.name, cursor);
            if (end < 0) {
                break;
            }
            VarInsnNode store = (VarInsnNode) code[cursor + 5];
            MethodInsnNode call = (MethodInsnNode) code[cursor + 8];
            JumpInsnNode branch = (JumpInsnNode) code[cursor + 11];
            MethodNode handler = findMethod(owner, call.name, call.desc);
            if (handler != null && accepts.test(call, handler)) {
                if (result != null || !isolated(target, body, cursor, end, store.var)) {
                    return null;
                }
                result = new StaticHeadMatch(code[cursor], code[end], branch.label, handler);
            }
            cursor = end + 1;
        }
        return result;
    }

    private static int parseStaticOneArgHead(BytecodeInstructions body, String owner, int start) {
        AbstractInsnNode[] code = body.code();
        if (code.length - start < 15 || !body.matches(start, CIR_ALLOCATION)
                || !(code[start + 5] instanceof VarInsnNode store)
                || store.getOpcode() != ASTORE || store.var < 1) {
            return -1;
        }
        int cirSlot = store.var;
        if (!local(ALOAD, 0).test(code[start + 6])
                || !local(ALOAD, cirSlot).test(code[start + 7])
                || !(code[start + 8] instanceof MethodInsnNode call)
                || call.getOpcode() != INVOKESTATIC
                || !owner.equals(call.owner)
                || !IBRT_HANDLER_DESC.equals(call.desc)
                || !call.name.startsWith("handler$")
                || !local(ALOAD, cirSlot).test(code[start + 9])
                || !CIR_CANCELLED.test(code[start + 10])
                || !(code[start + 11] instanceof JumpInsnNode branch) || branch.getOpcode() != IFEQ
                || !local(ALOAD, cirSlot).test(code[start + 12])
                || !CIR_RETURN_VALUE.test(code[start + 13])) {
            return -1;
        }
        int cursor = start + 14;
        if (cursor < code.length && code[cursor] instanceof TypeInsnNode cast
                && cast.getOpcode() == CHECKCAST && RENDER_TYPE_SET_INTERNAL.equals(cast.desc)) {
            cursor++;
        }
        if (cursor >= code.length || code[cursor].getOpcode() != ARETURN
                || !Integer.valueOf(cursor + 1).equals(body.labels().get(branch.label))) {
            return -1;
        }
        return cursor;
    }

    private static boolean isolated(MethodNode target, BytecodeInstructions body, int start, int end, int cirLocal) {
        AbstractInsnNode[] code = body.code();
        Predicate<LabelNode> entersInterior = label -> {
            Integer idx = body.labels().get(label);
            return idx != null && start < idx && idx <= end;
        };
        for (int i = 0; i < code.length; i++) {
            if (start <= i && i <= end) {
                continue;
            }
            AbstractInsnNode node = code[i];
            if (node instanceof VarInsnNode var && var.var == cirLocal
                    || node instanceof IincInsnNode inc && inc.var == cirLocal
                    || node instanceof JumpInsnNode jump && entersInterior.test(jump.label)
                    || node instanceof TableSwitchInsnNode table && (entersInterior.test(table.dflt)
                    || table.labels.stream().anyMatch(entersInterior))
                    || node instanceof LookupSwitchInsnNode lookup && (entersInterior.test(lookup.dflt)
                    || lookup.labels.stream().anyMatch(entersInterior))) {
                return false;
            }
        }
        return target.tryCatchBlocks == null || target.tryCatchBlocks.stream().noneMatch(tc ->
                entersInterior.test(tc.handler)
                        || body.labels().getOrDefault(tc.start, code.length) <= end
                        && body.labels().getOrDefault(tc.end, 0) > start);
    }

    private static boolean isGetBlockCall(AbstractInsnNode node) {
        return node instanceof MethodInsnNode call
                && call.getOpcode() == INVOKEVIRTUAL
                && "m_60734_".equals(call.name)
                && ("()" + BLOCK_DESC).equals(call.desc)
                && (BLOCK_STATE_INTERNAL.equals(call.owner) || BLOCK_STATE_BASE_INTERNAL.equals(call.owner));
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

    private static Predicate<AbstractInsnNode> local(int opcode, int slot) {
        return node -> node instanceof VarInsnNode var && var.getOpcode() == opcode && var.var == slot;
    }
}
