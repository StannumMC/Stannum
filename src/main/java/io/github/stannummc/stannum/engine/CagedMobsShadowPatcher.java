package io.github.stannummc.stannum.engine;

import io.github.stannummc.stannum.compat.CagedMobsShadowCompat;
import io.github.stannummc.stannum.compat.OptimizationWarnings;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.ArrayList;
import java.util.List;

import static org.objectweb.asm.Opcodes.*;

/**
 * ASM {@code postApply} patcher for:
 * <ul>
 *   <li>Skipping {@code com.corgam.cagedmobs.blocks.mob_cage.MobCageRenderer.render} during
 *       Oculus/Mekalus shadow passes (cage block itself still casts terrain shadow).</li>
 *   <li>Restoring Iris {@code entityShadowDistanceMultiplier} BlockEntity culling on Embeddium
 *       via {@code ShadowRenderer.renderShadows} + {@code BlockEntityRenderDispatcher.m_112267_}.</li>
 * </ul>
 */
public final class CagedMobsShadowPatcher {
    public static final String CAGED_MOBS_MIXIN =
            "io.github.stannummc.stannum.mixin.cagedmobs.CagedMobsShadowMixin";
    public static final String SHADOW_BER_DISTANCE_MIXIN =
            "io.github.stannummc.stannum.mixin.oculus.ShadowBerDistanceMixin";

    public static final String MOB_CAGE_RENDERER =
            "com.corgam.cagedmobs.blocks.mob_cage.MobCageRenderer";
    public static final String SHADOW_RENDERER =
            "net.irisshaders.iris.shadows.ShadowRenderer";
    public static final String BER_DISPATCHER =
            "net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher";

    private static final String MOB_CAGE_RENDERER_INT = MOB_CAGE_RENDERER.replace('.', '/');
    private static final String SHADOW_RENDERER_INT = SHADOW_RENDERER.replace('.', '/');
    private static final String BER_DISPATCHER_INT = BER_DISPATCHER.replace('.', '/');
    private static final String COMPAT_INT =
            CagedMobsShadowCompat.class.getName().replace('.', '/');

    private static final String CAGE_RENDER_DESC =
            "(Lcom/corgam/cagedmobs/blocks/mob_cage/MobCageBlockEntity;F"
                    + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                    + "Lnet/minecraft/client/renderer/MultiBufferSource;II)V";
    private static final String SHADOW_RENDER_DESC =
            "(Lnet/irisshaders/iris/mixin/LevelRendererAccessor;Lnet/minecraft/client/Camera;)V";
    private static final String SHADOW_RENDER_BE_OWNER =
            "net/irisshaders/iris/shadows/ShadowRenderingState";
    private static final String SHADOW_RENDER_BE_DESC =
            "(Lnet/irisshaders/iris/shadows/ShadowRenderer;"
                    + "Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;"
                    + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                    + "Lnet/minecraft/client/Camera;DDDFZZ)I";
    private static final String BER_RENDER_DESC =
            "(Lnet/minecraft/world/level/block/entity/BlockEntity;F"
                    + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                    + "Lnet/minecraft/client/renderer/MultiBufferSource;)V";

    private CagedMobsShadowPatcher() {}

    public static boolean matchesCagedMobs(BytecodeProbe probe) {
        if (probe == null) {
            return false;
        }
        return probe.hasMethod("net.irisshaders.iris.shadows.ShadowRenderingState",
                "areShadowsCurrentlyBeingRendered", "()Z")
                && probe.hasMethod(MOB_CAGE_RENDERER, "render", CAGE_RENDER_DESC);
    }

    public static boolean matchesShadowBerDistance(BytecodeProbe probe) {
        if (probe == null) {
            return false;
        }
        return probe.hasField(SHADOW_RENDERER, "halfPlaneLength", "F")
                && probe.hasField(SHADOW_RENDERER, "renderDistanceMultiplier", "F")
                && probe.hasField(SHADOW_RENDERER, "entityShadowDistanceMultiplier", "F")
                && probe.methodCalls(SHADOW_RENDERER, "renderShadows", SHADOW_RENDER_DESC,
                        SHADOW_RENDER_BE_OWNER, "renderBlockEntities", SHADOW_RENDER_BE_DESC)
                && probe.hasMethod(BER_DISPATCHER, "m_112267_", BER_RENDER_DESC);
    }

    public static boolean patchPostApply(String targetClassName, ClassNode targetClass) {
        if (targetClass == null || targetClassName == null) {
            return false;
        }
        try {
            return switch (targetClassName) {
                case MOB_CAGE_RENDERER -> patchMobCageRenderer(targetClass);
                case SHADOW_RENDERER -> patchShadowRenderer(targetClass);
                case BER_DISPATCHER -> patchBlockEntityRenderDispatcher(targetClass);
                default -> false;
            };
        } catch (Throwable failure) {
            OptimizationWarnings.fallback("cagedmobs:CagedMobsShadowPatcher", targetClassName, failure);
            return false;
        }
    }

    public static boolean patchMobCageRenderer(ClassNode target) {
        if (target == null || !MOB_CAGE_RENDERER_INT.equals(target.name) || target.methods == null) {
            return false;
        }
        MethodNode render = findMethod(target, "render", CAGE_RENDER_DESC);
        if (render == null || alreadyCalls(render, COMPAT_INT, "shouldSkipCagedMobRender")) {
            return false;
        }
        LabelNode continueLabel = new LabelNode();
        InsnList guard = new InsnList();
        guard.add(new MethodInsnNode(INVOKESTATIC, COMPAT_INT, "shouldSkipCagedMobRender", "()Z", false));
        guard.add(new JumpInsnNode(IFEQ, continueLabel));
        guard.add(new InsnNode(RETURN));
        guard.add(continueLabel);
        guard.add(sameEntryFrame(render, new Object[]{
                MOB_CAGE_RENDERER_INT,
                "com/corgam/cagedmobs/blocks/mob_cage/MobCageBlockEntity",
                FLOAT,
                "com/mojang/blaze3d/vertex/PoseStack",
                "net/minecraft/client/renderer/MultiBufferSource",
                INTEGER,
                INTEGER
        }));
        render.instructions.insert(guard);
        render.maxStack = Math.max(render.maxStack, 1);
        return true;
    }

    private static final String WRAPPER_RENDER_BE_DESC =
            "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;DDDFZZFFF)I";

    public static boolean patchShadowRenderer(ClassNode target) {
        if (target == null || !SHADOW_RENDERER_INT.equals(target.name) || target.methods == null) {
            return false;
        }
        MethodNode renderShadows = findMethod(target, "renderShadows", SHADOW_RENDER_DESC);
        if (renderShadows == null || alreadyCalls(renderShadows, COMPAT_INT, "renderShadowBlockEntities")) {
            return false;
        }
        List<MethodInsnNode> calls = new ArrayList<>();
        for (AbstractInsnNode insn : renderShadows.instructions) {
            if (insn instanceof MethodInsnNode call
                    && call.getOpcode() == INVOKESTATIC
                    && SHADOW_RENDER_BE_OWNER.equals(call.owner)
                    && "renderBlockEntities".equals(call.name)
                    && SHADOW_RENDER_BE_DESC.equals(call.desc)) {
                calls.add(call);
            }
        }
        if (calls.isEmpty()) {
            return false;
        }

        // Push the 3 float distance fields right before each invokestatic and redirect to our try/finally wrapper.
        // Zero new branches, frames, or try-catch blocks are added to renderShadows.
        for (MethodInsnNode call : calls) {
            InsnList extraArgs = new InsnList();
            extraArgs.add(new VarInsnNode(ALOAD, 0));
            extraArgs.add(new FieldInsnNode(GETFIELD, SHADOW_RENDERER_INT, "halfPlaneLength", "F"));
            extraArgs.add(new VarInsnNode(ALOAD, 0));
            extraArgs.add(new FieldInsnNode(GETFIELD, SHADOW_RENDERER_INT, "renderDistanceMultiplier", "F"));
            extraArgs.add(new VarInsnNode(ALOAD, 0));
            extraArgs.add(new FieldInsnNode(GETFIELD, SHADOW_RENDERER_INT, "entityShadowDistanceMultiplier", "F"));
            renderShadows.instructions.insertBefore(call, extraArgs);
            call.owner = COMPAT_INT;
            call.name = "renderShadowBlockEntities";
            call.desc = WRAPPER_RENDER_BE_DESC;
            call.itf = false;
        }
        renderShadows.maxStack = Math.max(renderShadows.maxStack + 4, 24);
        return true;
    }

    public static boolean patchBlockEntityRenderDispatcher(ClassNode target) {
        if (target == null || !BER_DISPATCHER_INT.equals(target.name) || target.methods == null) {
            return false;
        }
        MethodNode render = findMethod(target, "m_112267_", BER_RENDER_DESC);
        if (render == null || alreadyCalls(render, COMPAT_INT, "shouldCullShadowBlockEntity")) {
            return false;
        }
        LabelNode continueLabel = new LabelNode();
        InsnList guard = new InsnList();
        guard.add(new VarInsnNode(ALOAD, 1));
        guard.add(new MethodInsnNode(INVOKESTATIC, COMPAT_INT, "shouldCullShadowBlockEntity",
                "(Lnet/minecraft/world/level/block/entity/BlockEntity;)Z", false));
        guard.add(new JumpInsnNode(IFEQ, continueLabel));
        guard.add(new InsnNode(RETURN));
        guard.add(continueLabel);
        guard.add(sameEntryFrame(render, new Object[]{
                BER_DISPATCHER_INT,
                "net/minecraft/world/level/block/entity/BlockEntity",
                FLOAT,
                "com/mojang/blaze3d/vertex/PoseStack",
                "net/minecraft/client/renderer/MultiBufferSource"
        }));
        render.instructions.insert(guard);
        render.maxStack = Math.max(render.maxStack, 1);
        return true;
    }

    private static boolean alreadyCalls(MethodNode method, String owner, String name) {
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof MethodInsnNode call && owner.equals(call.owner) && name.equals(call.name)) {
                return true;
            }
        }
        return false;
    }

    private static FrameNode sameEntryFrame(MethodNode method, Object[] entryLocals) {
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof FrameNode frame) {
                if (frame.type == F_NEW) {
                    return new FrameNode(F_NEW, entryLocals.length, entryLocals, 0, null);
                }
                break;
            }
        }
        return new FrameNode(F_SAME, 0, null, 0, null);
    }

    private static MethodNode findMethod(ClassNode node, String name, String desc) {
        if (node.methods == null) {
            return null;
        }
        for (MethodNode method : node.methods) {
            if (name.equals(method.name) && desc.equals(method.desc)) {
                return method;
            }
        }
        return null;
    }
}
