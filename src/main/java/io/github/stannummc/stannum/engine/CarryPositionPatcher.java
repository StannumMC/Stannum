package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Label;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.of;
import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class CarryPositionPatcher {
    static final String HANDLER = "tschipp.carryon.common.carry.PlacementHandler";
    private static final String HOOK = "io/github/stannummc/stannum/compat/CarryPositions";
    private static final String PLAYER = "Lnet/minecraft/server/level/ServerPlayer;";
    private static final String POS = "Lnet/minecraft/core/BlockPos;";
    private static final String VEC = "Lnet/minecraft/world/phys/Vec3;";

    private CarryPositionPatcher() {}

    static boolean compatible(BytecodeProbe p) {
        return placement(p.findClass(HANDLER), false)
                && entity(p.findClass("net.minecraft.world.entity.Entity"), false)
                && center(p.findClass("net.minecraft.core.BlockPos"), false)
                && original(method(p.findClass("net.minecraft.world.phys.Vec3"), "m_82512_", "(Lnet/minecraft/core/Vec3i;)" + VEC),
                        "1fc48f47b7b987f631d66b10");
    }

    static boolean entity(ClassNode node, boolean apply) {
        if (!original(method(node, "m_20183_", "()" + POS), "a67e2f01ec5d07ad0528a7d7")
                || !original(method(node, "m_20238_", "(" + VEC + ")D"), "aa1517aa67240e99ef9cc5b5")
                || !TargetSelectionPatcher.coordinates(node) || node.interfaces.contains(HOOK + "$Coordinates")) return false;
        if (apply) node.interfaces.add(HOOK + "$Coordinates");
        return true;
    }

    static boolean center(ClassNode node, boolean apply) {
        if (!original(method(node, "m_252807_", "()" + VEC), "c68ce04d3fcf2017cd83e479")
                || node.interfaces.contains(HOOK + "$Center")) return false;
        if (apply) node.interfaces.add(HOOK + "$Center");
        return true;
    }

    static boolean placement(ClassNode node, boolean apply) {
        var block = method(node, "getDeathPlacementPos", "(Lnet/minecraft/world/level/block/state/BlockState;" + PLAYER + ")" + POS);
        var entity = method(node, "getEntityDropPos", "(Lnet/minecraft/world/entity/Entity;" + PLAYER + ")" + VEC);
        if (!original(block, "4806133adc8c5b3e92c58734") || !original(entity, "7b80143b4c47b9f0e48bd6c5")
                || !original(method(node, "getNearbyPositions", "(" + PLAYER + ")Ljava/util/List;"), "ea543412a9eeb970ccd90d93")
                || !original(method(node, "lambda$getNearbyPositions$0", "(" + PLAYER + POS + ")D"),
                        "44413ad83919e265e25ba302")) return false;
        if (apply) {
            replaceIterator(block, 1);
            replaceIterator(entity, 18);
        }
        return true;
    }

    private static void replaceIterator(MethodNode m, int start) {
        var code = of(m).code();
        var select = new MethodNode();
        Label normal = new Label(), done = new Label();
        select.visitInsn(DUP);
        select.visitMethodInsn(INVOKESTATIC, HOOK, "start", "(" + PLAYER + ")Ljava/util/Iterator;", false);
        select.visitInsn(DUP);
        select.visitJumpInsn(IFNULL, normal);
        select.visitInsn(SWAP);
        select.visitInsn(POP);
        select.visitJumpInsn(GOTO, done);
        select.visitLabel(normal);
        select.visitInsn(POP);
        select.instructions.add(code[start].clone(null));
        select.instructions.add(code[start + 1].clone(null));
        select.visitLabel(done);
        m.instructions.insertBefore(code[start], select.instructions);
        m.instructions.remove(code[start]);
        m.instructions.remove(code[start + 1]);
    }
}
