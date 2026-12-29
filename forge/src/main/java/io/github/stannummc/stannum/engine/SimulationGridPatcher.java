package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Label;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.of;
import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class SimulationGridPatcher {
    static final String MINE = "dev.ftb.mods.ftbultimine.shape.ShapelessShape";
    static final String QUESTS = "dev.ftb.mods.ftbquests.util.DeferredInventoryDetection";
    static final String FLOWER = "vazkii.botania.common.block.flower.generating.DandelifeonBlockEntity";
    private static final String CONTEXT = "dev/ftb/mods/ftbultimine/shape/ShapeContext";
    private static final String POS = "net/minecraft/core/BlockPos";
    private static final String KEY = "L" + POS + "$MutableBlockPos;";
    private static final String HELPER = "io/github/stannummc/stannum/compat/SimulationGrid";
    private static final String TABLE = FLOWER.replace('.', '/') + "$CellTable";

    private SimulationGridPatcher() {}

    static boolean mineCompatible(BytecodeProbe p) {
        if (!mine(p.findClass(MINE), false)) return false;
        var context = p.findClass(CONTEXT);
        var vec = p.findClass("net.minecraft.core.Vec3i");
        return context != null && (context.access & ACC_FINAL) != 0
                && original(method(context, "pos", "()L" + POS + ";"), "f0d1407d122b8f57445dfe4d")
                && original(method(context, "maxBlocks", "()I"), "3ec9af79f1fda8d53498d32d")
                && original(method(vec, "hashCode", "()I"), "d67c5ed68983a83b09ee848b")
                && original(method(vec, "equals", "(Ljava/lang/Object;)Z"), "acf7897ed03d0fbdb558df65")
                && original(method(p.findClass(POS), "m_121955_", "(Lnet/minecraft/core/Vec3i;)L" + POS + ";"),
                "305da40ea8254a0c67d26710")
                && original(method(p.findClass(POS + "$MutableBlockPos"), "m_122178_", "(III)" + KEY),
                "8e0f46659732091e1b7c5d98");
    }

    static boolean mine(ClassNode node, boolean apply) {
        var walk = method(node, "walk", "(L" + CONTEXT + ";Ljava/util/HashSet;Z)V");
        if (!original(walk, "f27a1e76f6c9bdefc221346b")
                || !original(method(node, "<clinit>", "()V"), "87525c5ded763ada8c2eb13d")) return false;
        if (!apply) return true;
        var code = of(walk).code();
        int cursor = walk.maxLocals++;
        var setup = new MethodNode();
        // Seed stays on the stack for the original add. ShapeContext is a final record with direct field getters.
        setup.visitInsn(DUP);
        setup.visitVarInsn(ALOAD, 1);
        setup.instructions.add(code[36].clone(null));
        setup.visitVarInsn(ILOAD, 3);
        setup.visitMethodInsn(INVOKESTATIC, HELPER, "cursor", "(L" + POS + ";IZ)" + KEY, false);
        setup.visitVarInsn(ASTORE, cursor);
        walk.instructions.insert(code[15], setup.instructions);
        var check = new MethodNode();
        check.visitVarInsn(ALOAD, 4);
        check.visitVarInsn(ALOAD, cursor);
        check.visitVarInsn(ALOAD, 6);
        check.visitVarInsn(ALOAD, 8);
        check.visitMethodInsn(INVOKESTATIC, HELPER, "visited",
                "(Ljava/util/Set;" + KEY + "L" + POS + ";L" + POS + ";)Z", false);
        check.instructions.add(new JumpInsnNode(IFNE, ((JumpInsnNode) code[60]).label));
        walk.instructions.insertBefore(code[53], check.instructions);
        walk.maxStack = Math.max(walk.maxStack, 5);
        return true;
    }

    static boolean quests(ClassNode node, boolean apply) {
        var tick = method(node, "tick", "(Lnet/minecraft/server/MinecraftServer;)V");
        if (!original(tick, "a6a674e95383b83c4b07ab65")) return false;
        if (!apply) return true;
        var code = of(tick).code();
        var first = new MethodNode();
        var ready = new Label();
        first.visitVarInsn(ALOAD, 1);
        first.visitJumpInsn(IFNONNULL, ready);
        for (int i = 3; i <= 6; i++) first.instructions.add(code[i].clone(null));
        first.visitLabel(ready);
        tick.instructions.insertBefore(code[37], first.instructions);
        tick.instructions.set(code[3], new InsnNode(ACONST_NULL));
        tick.instructions.remove(code[4]);
        tick.instructions.remove(code[5]);
        // An empty traversal still resolves the original consumer and performs its null check.
        var empty = new MethodNode();
        var present = new Label();
        empty.visitInsn(DUP);
        empty.visitJumpInsn(IFNONNULL, present);
        empty.visitInsn(POP);
        empty.visitMethodInsn(INVOKESTATIC, "java/util/Collections", "emptySet", "()Ljava/util/Set;", false);
        empty.visitLabel(present);
        tick.instructions.insert(code[42], empty.instructions);
        return true;
    }

    static boolean flowerCompatible(BytecodeProbe p) {
        if (!flower(p.findClass(FLOWER), false)) return false;
        var table = p.findClass(TABLE);
        return original(method(table, "<init>", "(IL" + FLOWER.replace('.', '/') + ";)V"), "b6e41d3e2f1eeae6f2a8b668")
                && original(method(table, "at", "(II)I"), "7271186d983ceab99877cd2e")
                && original(method(table, "getAdjCells", "(II)I"), "9eee72b8f3c13a1b831d8e30")
                && original(method(p.findClass(FLOWER + "$Cell"), "isLive", "(I)Z"), "27ecd80760a967ed41ecb41d");
    }

    static boolean flower(ClassNode node, boolean apply) {
        var m = method(node, "runSimulation", "()V");
        if (!original(m, "67034d741554d205a45eedb7")) return false;
        if (!apply) return true;
        var code = of(m).code();
        int grid = m.maxLocals++, enabled = m.maxLocals++, first = m.maxLocals++, middle = m.maxLocals++, last = m.maxLocals++;
        var setup = new MethodNode();
        setup.visitVarInsn(ALOAD, 1);
        setup.visitFieldInsn(GETFIELD, TABLE, "cells", "[[I");
        setup.visitInsn(DUP);
        setup.visitVarInsn(ASTORE, grid);
        setup.visitVarInsn(ALOAD, 1);
        setup.visitFieldInsn(GETFIELD, TABLE, "diameter", "I");
        setup.visitFieldInsn(GETSTATIC, node.name, "ADJACENT_BLOCKS", "[[I");
        setup.visitMethodInsn(INVOKESTATIC, HELPER, "standardGrid", "([[II[[I)Z", false);
        setup.visitVarInsn(ISTORE, enabled);
        setup.visitInsn(ICONST_0);
        setup.visitVarInsn(ISTORE, first);
        setup.visitInsn(ICONST_0);
        setup.visitVarInsn(ISTORE, middle);
        m.instructions.insert(code[6], setup.instructions);

        var row = new MethodNode();
        var skip = new Label();
        row.visitVarInsn(ILOAD, enabled);
        row.visitJumpInsn(IFEQ, skip);
        column(row, grid, 0, first);
        column(row, grid, 1, middle);
        row.visitLabel(skip);
        m.instructions.insertBefore(code[19], row.instructions);

        var next = new MethodNode();
        Label fallback = new Label(), done = new Label(), dead = new Label();
        next.visitVarInsn(ILOAD, enabled);
        next.visitJumpInsn(IFEQ, fallback);
        column(next, grid, 2, last);
        next.visitVarInsn(ILOAD, first);
        next.visitVarInsn(ILOAD, middle);
        next.visitInsn(IADD);
        next.visitVarInsn(ILOAD, last);
        next.visitInsn(IADD);
        next.visitVarInsn(ILOAD, 6);
        next.visitJumpInsn(IFLT, dead);
        next.visitInsn(ICONST_1);
        next.visitInsn(ISUB);
        next.visitLabel(dead);
        next.visitVarInsn(ILOAD, middle);
        next.visitVarInsn(ISTORE, first);
        next.visitVarInsn(ILOAD, last);
        next.visitVarInsn(ISTORE, middle);
        next.visitJumpInsn(GOTO, done);
        next.visitLabel(fallback);
        for (int i = 30; i <= 33; i++) next.instructions.add(code[i].clone(null));
        next.visitLabel(done);
        m.instructions.insertBefore(code[30], next.instructions);
        for (int i = 30; i <= 33; i++) m.instructions.remove(code[i]);
        return true;
    }

    private static void column(MethodNode m, int grid, int offset, int result) {
        m.visitVarInsn(ALOAD, grid);
        m.visitVarInsn(ILOAD, 4);
        if (offset == 2) m.visitVarInsn(ILOAD, 5);
        m.visitInsn(ICONST_0 + offset);
        if (offset == 2) m.visitInsn(IADD);
        m.visitMethodInsn(INVOKESTATIC, HELPER, "column", "([[III)I", false);
        m.visitVarInsn(ISTORE, result);
    }
}
