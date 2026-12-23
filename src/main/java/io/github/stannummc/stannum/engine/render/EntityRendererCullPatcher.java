package io.github.stannummc.stannum.engine.render;

import io.github.stannummc.stannum.compat.OptimizationWarnings;
import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.IincInsnNode;
import org.objectweb.asm.tree.InsnList;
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
import static io.github.stannummc.stannum.engine.BytecodeInstructions.variable;
import static org.objectweb.asm.Opcodes.*;

/**
 * ASM {@code postApply} patcher eliminating {@code AABB.inflate(0.5)} ({@code 49.3 MiB}) and
 * fallback {@code new AABB(x-2..)} allocations inside {@code EntityRenderer.m_5523_} ({@code shouldRender})
 * by routing the bounding-box check through {@code SubtleEffectsFastCompat.isEntityVisible(Entity, Frustum)}.
 *
 * <p>Ordinary injections after the visibility check can consume the replacement result.
 * Deferred MixinExtras wrappers still need the original call and its operands.
 *
 * <p>Kill-switch: {@code -Dstannum.entityCullNoAlloc=false}.
 */
public final class EntityRendererCullPatcher {
    public static final String PROPERTY = "stannum.entityCullNoAlloc";
    public static final boolean ENABLED = Boolean.parseBoolean(System.getProperty(PROPERTY, "true"));

    public static final String ENTITY_RENDERER = "net.minecraft.client.renderer.entity.EntityRenderer";
    private static final String ENTITY_RENDERER_INTERNAL = ENTITY_RENDERER.replace('.', '/');
    private static final String ENTITY_INTERNAL = "net/minecraft/world/entity/Entity";
    private static final String AABB_INTERNAL = "net/minecraft/world/phys/AABB";
    private static final String FRUSTUM_INTERNAL = "net/minecraft/client/renderer/culling/Frustum";
    private static final String VISIBILITY_WRAPPER_ARGS = "(L" + FRUSTUM_INTERNAL + ";L" + AABB_INTERNAL
            + ";Lcom/llamalad7/mixinextras/injector/wrapoperation/Operation;";
    private static final String COMPAT_INTERNAL = "io/github/stannummc/stannum/compat/SubtleEffectsFastCompat";

    private static final String SHOULD_RENDER_NAME = "m_5523_";
    private static final String SHOULD_RENDER_DESC =
            "(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/culling/Frustum;DDD)Z";

    private EntityRendererCullPatcher() {}

    public static boolean matches(BytecodeProbe probe) {
        return probe.hasField(AABB_INTERNAL.replace('/', '.'), "f_82288_", "D")
                && probe.hasField(AABB_INTERNAL.replace('/', '.'), "f_82293_", "D")
                && probe.resolveMethod(ENTITY_RENDERER, SHOULD_RENDER_NAME, SHOULD_RENDER_DESC,
                method -> findInflateCullSequence(BytecodeInstructions.of(method)) >= 0) != null;
    }

    public static boolean patch(ClassNode target) {
        try {
            if (target == null || !ENTITY_RENDERER_INTERNAL.equals(target.name) || !ENABLED) {
                return false;
            }
            MethodNode method = findMethod(target, SHOULD_RENDER_NAME, SHOULD_RENDER_DESC);
            if (method == null || hasVisibilityWrapper(target)) {
                return false;
            }
            BytecodeInstructions body = BytecodeInstructions.of(method);
            int start = findInflateCullSequence(body);
            if (start < 0) {
                return false;
            }
            int end = start + 43;
            AbstractInsnNode[] code = body.code();
            int aabbSlot = ((VarInsnNode) code[start + 4]).var;
            if (!isolatedRegionAndLocal(method, body, start, end, aabbSlot)) {
                return false;
            }

            InsnList replacement = new InsnList();
            replacement.add(new VarInsnNode(ALOAD, 1));
            replacement.add(new VarInsnNode(ALOAD, 2));
            replacement.add(new MethodInsnNode(INVOKESTATIC, COMPAT_INTERNAL, "isEntityVisible",
                    "(L" + ENTITY_INTERNAL + ";L" + FRUSTUM_INTERNAL + ";)Z", false));

            replaceRange(method, code[start], code[end], replacement);
            stripFrames(method);
            if (method.localVariables != null) {
                method.localVariables.clear();
            }
            return true;
        } catch (Throwable failure) {
            OptimizationWarnings.fallback("EntityRendererCullPatcher", ENTITY_RENDERER, failure);
            return false;
        }
    }

    // MixinExtras merges the handler before postApply but can wrap Frustum.isVisible afterwards.
    private static boolean hasVisibilityWrapper(ClassNode target) {
        for (MethodNode handler : target.methods) {
            if (handler.desc.startsWith(VISIBILITY_WRAPPER_ARGS) && handler.desc.endsWith(")Z")
                    && BytecodeInstructions.mergedOwner(handler) != null) {
                return true;
            }
        }
        return false;
    }

    /**
     * Locates the exact 44-instruction vanilla sequence:
     * {@code AABB a = entity.m_6921_().m_82400_(0.5D); if (a.m_82392_() || a.m_82309_() == 0.0D) a = new AABB(x±2..); frustum.m_113029_(a)}.
     */
    private static int findInflateCullSequence(BytecodeInstructions body) {
        AbstractInsnNode[] code = body.code();
        int match = -1;
        for (int i = 0; i <= code.length - 44; i++) {
            if (!body.matches(i, List.of(
                    variable(ALOAD, 1),
                    member(INVOKEVIRTUAL, ENTITY_INTERNAL, "m_6921_", "()L" + AABB_INTERNAL + ";"),
                    node -> node instanceof LdcInsnNode ldc && Double.valueOf(0.5D).equals(ldc.cst),
                    member(INVOKEVIRTUAL, AABB_INTERNAL, "m_82400_", "(D)L" + AABB_INTERNAL + ";")))) {
                continue;
            }
            if (!(code[i + 4] instanceof VarInsnNode store1) || store1.getOpcode() != ASTORE) {
                continue;
            }
            int slot = store1.var;
            if (!body.matches(i + 5, List.of(
                    variable(ALOAD, slot),
                    member(INVOKEVIRTUAL, AABB_INTERNAL, "m_82392_", "()Z"),
                    opcode(IFNE)))
                    || !body.jumpsTo(i + 7, i + 13)) {
                continue;
            }
            if (!body.matches(i + 8, List.of(
                    variable(ALOAD, slot),
                    member(INVOKEVIRTUAL, AABB_INTERNAL, "m_82309_", "()D"),
                    opcode(DCONST_0),
                    opcode(DCMPL),
                    opcode(IFNE)))
                    || !body.jumpsTo(i + 12, i + 41)) {
                continue;
            }
            if (!body.matches(i + 13, List.of(
                    node -> node instanceof TypeInsnNode t && t.getOpcode() == NEW && AABB_INTERNAL.equals(t.desc),
                    opcode(DUP),
                    variable(ALOAD, 1),
                    member(INVOKEVIRTUAL, ENTITY_INTERNAL, "m_20185_", "()D"),
                    node -> node instanceof LdcInsnNode ldc && Double.valueOf(2.0D).equals(ldc.cst),
                    opcode(DSUB),
                    variable(ALOAD, 1),
                    member(INVOKEVIRTUAL, ENTITY_INTERNAL, "m_20186_", "()D"),
                    node -> node instanceof LdcInsnNode ldc && Double.valueOf(2.0D).equals(ldc.cst),
                    opcode(DSUB),
                    variable(ALOAD, 1),
                    member(INVOKEVIRTUAL, ENTITY_INTERNAL, "m_20189_", "()D"),
                    node -> node instanceof LdcInsnNode ldc && Double.valueOf(2.0D).equals(ldc.cst),
                    opcode(DSUB),
                    variable(ALOAD, 1),
                    member(INVOKEVIRTUAL, ENTITY_INTERNAL, "m_20185_", "()D"),
                    node -> node instanceof LdcInsnNode ldc && Double.valueOf(2.0D).equals(ldc.cst),
                    opcode(DADD),
                    variable(ALOAD, 1),
                    member(INVOKEVIRTUAL, ENTITY_INTERNAL, "m_20186_", "()D"),
                    node -> node instanceof LdcInsnNode ldc && Double.valueOf(2.0D).equals(ldc.cst),
                    opcode(DADD),
                    variable(ALOAD, 1),
                    member(INVOKEVIRTUAL, ENTITY_INTERNAL, "m_20189_", "()D"),
                    node -> node instanceof LdcInsnNode ldc && Double.valueOf(2.0D).equals(ldc.cst),
                    opcode(DADD),
                    member(INVOKESPECIAL, AABB_INTERNAL, "<init>", "(DDDDDD)V"),
                    variable(ASTORE, slot)))) {
                continue;
            }
            if (!body.matches(i + 41, List.of(
                    variable(ALOAD, 2),
                    variable(ALOAD, slot),
                    member(INVOKEVIRTUAL, FRUSTUM_INTERNAL, "m_113029_", "(L" + AABB_INTERNAL + ";)Z")))) {
                continue;
            }
            if (match >= 0) {
                return -1; // ambiguous
            }
            match = i;
        }
        return match;
    }

    private static boolean isolatedRegionAndLocal(MethodNode method, BytecodeInstructions body,
                                                  int start, int end, int local) {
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
            if (node instanceof VarInsnNode var && var.var == local
                    || node instanceof IincInsnNode inc && inc.var == local
                    || node instanceof JumpInsnNode jump && entersInterior.test(jump.label)
                    || node instanceof TableSwitchInsnNode ts && (entersInterior.test(ts.dflt)
                    || ts.labels.stream().anyMatch(entersInterior))
                    || node instanceof LookupSwitchInsnNode ls && (entersInterior.test(ls.dflt)
                    || ls.labels.stream().anyMatch(entersInterior))) {
                return false;
            }
        }
        return method.tryCatchBlocks == null || method.tryCatchBlocks.stream().noneMatch(tc ->
                entersInterior.test(tc.handler)
                        || body.labels().getOrDefault(tc.start, code.length) <= end
                        && body.labels().getOrDefault(tc.end, 0) > start);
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

    private static void stripFrames(MethodNode method) {
        for (AbstractInsnNode node = method.instructions.getFirst(); node != null; ) {
            AbstractInsnNode next = node.getNext();
            if (node instanceof FrameNode) {
                method.instructions.remove(node);
            }
            node = next;
        }
    }

    private static MethodNode findMethod(ClassNode owner, String name, String desc) {
        if (owner.methods == null) {
            return null;
        }
        for (MethodNode m : owner.methods) {
            if (name.equals(m.name) && desc.equals(m.desc)) {
                return m;
            }
        }
        return null;
    }
}
