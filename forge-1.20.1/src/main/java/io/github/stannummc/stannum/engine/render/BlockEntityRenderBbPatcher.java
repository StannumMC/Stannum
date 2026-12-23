package io.github.stannummc.stannum.engine.render;

import io.github.stannummc.stannum.compat.BlockEntityRenderBbCompat;
import io.github.stannummc.stannum.compat.OptimizationWarnings;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import static org.objectweb.asm.Opcodes.*;

/**
 * ASM {@code postApply} patcher adding a lightweight cached {@code getRenderBoundingBox()}
 * override onto {@code net.minecraft.world.level.block.entity.BlockEntity} when it relies on
 * Forge's default {@code IForgeBlockEntity.getRenderBoundingBox()} (which otherwise allocates
 * fresh {@code BlockPos} and {@code AABB} objects on every frustum visibility check).
 *
 * <p>Declines cleanly if {@code BlockEntity} already declares {@code getRenderBoundingBox()}
 * (e.g. another mod/Forge version) or does not directly implement {@code IForgeBlockEntity}.
 */
public final class BlockEntityRenderBbPatcher {
    public static final String MIXIN = "io.github.stannummc.stannum.mixin.forge.BlockEntityRenderBbMixin";
    public static final String BLOCK_ENTITY = "net.minecraft.world.level.block.entity.BlockEntity";
    public static final String IFORGE_BLOCK_ENTITY = "net.minecraftforge.common.extensions.IForgeBlockEntity";
    public static final String BLOCK = "net.minecraft.world.level.block.Block";
    public static final String BLOCK_STATE = "net.minecraft.world.level.block.state.BlockState";
    public static final String BLOCK_POS = "net.minecraft.core.BlockPos";
    public static final String AABB = "net.minecraft.world.phys.AABB";

    private static final String BLOCK_ENTITY_INT = BLOCK_ENTITY.replace('.', '/');
    private static final String IFORGE_BE_INT = IFORGE_BLOCK_ENTITY.replace('.', '/');
    private static final String BLOCK_STATE_INT = BLOCK_STATE.replace('.', '/');
    private static final String BLOCK_POS_INT = BLOCK_POS.replace('.', '/');
    private static final String AABB_INT = AABB.replace('.', '/');
    private static final String BLOCK_ENTITY_DESC = "L" + BLOCK_ENTITY_INT + ";";
    private static final String BLOCK_STATE_DESC = "L" + BLOCK_STATE_INT + ";";
    private static final String BLOCK_POS_DESC = "L" + BLOCK_POS_INT + ";";
    private static final String AABB_DESC = "L" + AABB_INT + ";";
    private static final String LEVEL_DESC = "Lnet/minecraft/world/level/Level;";

    private static final String COMPAT_INT = BlockEntityRenderBbCompat.class.getName().replace('.', '/');
    private static final String ENTRY_INT = BlockEntityRenderBbCompat.Entry.class.getName().replace('.', '/');
    private static final String ENTRY_DESC = "L" + ENTRY_INT + ";";
    private static final String FIELD_NAME = "stannum$renderBbEntry";
    private static final String METHOD_NAME = "getRenderBoundingBox";
    private static final String METHOD_DESC = "()" + AABB_DESC;

    private BlockEntityRenderBbPatcher() {}

    public static boolean matches(BytecodeProbe probe) {
        if (probe == null) {
            return false;
        }
        return probe.hasMethod(IFORGE_BLOCK_ENTITY, METHOD_NAME, METHOD_DESC)
                && probe.hasMethod(BLOCK_ENTITY, "m_58900_", "()" + BLOCK_STATE_DESC)
                && probe.hasMethod(BLOCK_ENTITY, "m_58899_", "()" + BLOCK_POS_DESC)
                && probe.hasMethod(BLOCK_ENTITY, "m_58904_", "()" + LEVEL_DESC)
                && !probe.hasMethod(BLOCK_ENTITY, METHOD_NAME, METHOD_DESC)
                && probe.hasMethod(BLOCK, "m_49967_", "()Z");
    }

    public static boolean patchPostApply(String targetClassName, ClassNode targetClass) {
        if (targetClass == null || !BLOCK_ENTITY.equals(targetClassName)) {
            return false;
        }
        try {
            return patchBlockEntity(targetClass);
        } catch (Throwable failure) {
            OptimizationWarnings.fallback("forge:BlockEntityRenderBbPatcher", targetClassName, failure);
            return false;
        }
    }

    public static boolean patchBlockEntity(ClassNode target) {
        if (target == null || !BLOCK_ENTITY_INT.equals(target.name)
                || target.methods == null || target.fields == null || target.interfaces == null
                || !BlockEntityRenderBbCompat.isEnabled()) {
            return false;
        }
        if (!target.interfaces.contains(IFORGE_BE_INT)) {
            return false;
        }
        // Idempotence and zero-conflict check: never overwrite an existing getRenderBoundingBox().
        if (hasMethod(target, METHOD_NAME, METHOD_DESC) || hasField(target, FIELD_NAME, ENTRY_DESC)) {
            return false;
        }
        if (!hasMethod(target, "m_58900_", "()" + BLOCK_STATE_DESC)
                || !hasMethod(target, "m_58899_", "()" + BLOCK_POS_DESC)) {
            return false;
        }

        target.fields.add(new FieldNode(
                ACC_PRIVATE | ACC_TRANSIENT | ACC_SYNTHETIC,
                FIELD_NAME,
                ENTRY_DESC,
                null,
                null));

        MethodNode override = new MethodNode(ACC_PUBLIC, METHOD_NAME, METHOD_DESC, null, null);
        InsnList out = override.instructions;
        LabelNode miss = new LabelNode();
        LabelNode done = new LabelNode();

        // BlockState state = this.m_58900_();
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new MethodInsnNode(INVOKEVIRTUAL, BLOCK_ENTITY_INT, "m_58900_", "()" + BLOCK_STATE_DESC, false));
        out.add(new VarInsnNode(ASTORE, 1));

        // BlockPos pos = this.m_58899_();
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new MethodInsnNode(INVOKEVIRTUAL, BLOCK_ENTITY_INT, "m_58899_", "()" + BLOCK_POS_DESC, false));
        out.add(new VarInsnNode(ASTORE, 2));

        // Entry entry = this.stannum$renderBbEntry;
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new FieldInsnNode(GETFIELD, BLOCK_ENTITY_INT, FIELD_NAME, ENTRY_DESC));
        out.add(new VarInsnNode(ASTORE, 3));

        // if (entry != null && entry.state == state && entry.pos == pos) return entry.aabb;
        out.add(new VarInsnNode(ALOAD, 3));
        out.add(new JumpInsnNode(IFNULL, miss));
        out.add(new VarInsnNode(ALOAD, 3));
        out.add(new FieldInsnNode(GETFIELD, ENTRY_INT, "state", BLOCK_STATE_DESC));
        out.add(new VarInsnNode(ALOAD, 1));
        out.add(new JumpInsnNode(IF_ACMPNE, miss));
        out.add(new VarInsnNode(ALOAD, 3));
        out.add(new FieldInsnNode(GETFIELD, ENTRY_INT, "pos", BLOCK_POS_DESC));
        out.add(new VarInsnNode(ALOAD, 2));
        out.add(new JumpInsnNode(IF_ACMPNE, miss));
        out.add(new VarInsnNode(ALOAD, 3));
        out.add(new FieldInsnNode(GETFIELD, ENTRY_INT, "aabb", AABB_DESC));
        out.add(new InsnNode(ARETURN));

        // miss: AABB aabb = IForgeBlockEntity.super.getRenderBoundingBox();
        out.add(miss);
        out.add(new FrameNode(F_APPEND, 3, new Object[]{BLOCK_STATE_INT, BLOCK_POS_INT, ENTRY_INT}, 0, null));
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new MethodInsnNode(INVOKESPECIAL, IFORGE_BE_INT, METHOD_NAME, METHOD_DESC, true));
        out.add(new VarInsnNode(ASTORE, 4));

        // if (BlockEntityRenderBbCompat.shouldCache(this, state, pos, aabb)) {
        //     this.stannum$renderBbEntry = new Entry(state, pos, aabb);
        // }
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new VarInsnNode(ALOAD, 1));
        out.add(new VarInsnNode(ALOAD, 2));
        out.add(new VarInsnNode(ALOAD, 4));
        out.add(new MethodInsnNode(INVOKESTATIC, COMPAT_INT, "shouldCache",
                "(" + BLOCK_ENTITY_DESC + BLOCK_STATE_DESC + BLOCK_POS_DESC + AABB_DESC + ")Z", false));
        out.add(new JumpInsnNode(IFEQ, done));
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new TypeInsnNode(NEW, ENTRY_INT));
        out.add(new InsnNode(DUP));
        out.add(new VarInsnNode(ALOAD, 1));
        out.add(new VarInsnNode(ALOAD, 2));
        out.add(new VarInsnNode(ALOAD, 4));
        out.add(new MethodInsnNode(INVOKESPECIAL, ENTRY_INT, "<init>",
                "(" + BLOCK_STATE_DESC + BLOCK_POS_DESC + AABB_DESC + ")V", false));
        out.add(new FieldInsnNode(PUTFIELD, BLOCK_ENTITY_INT, FIELD_NAME, ENTRY_DESC));

        // done: return aabb;
        out.add(done);
        out.add(new FrameNode(F_APPEND, 1, new Object[]{AABB_INT}, 0, null));
        out.add(new VarInsnNode(ALOAD, 4));
        out.add(new InsnNode(ARETURN));

        override.maxStack = 6;
        override.maxLocals = 5;
        target.methods.add(override);
        return true;
    }

    private static boolean hasMethod(ClassNode node, String name, String desc) {
        for (MethodNode m : node.methods) {
            if (name.equals(m.name) && desc.equals(m.desc)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasField(ClassNode node, String name, String desc) {
        for (FieldNode f : node.fields) {
            if (name.equals(f.name) && desc.equals(f.desc)) {
                return true;
            }
        }
        return false;
    }
}
