package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Label;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.of;
import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class CombatLookupPatcher {
    static final String OBB = "yesman.epicfight.api.collider.OBBCollider";
    static final String RANKS = "mods.flammpfeil.slashblade.capability.concentrationrank.IConcentrationRank$ConcentrationRanks";
    private static final String VEC = "Lnet/minecraft/world/phys/Vec3;";
    private static final String BOX = "Lyesman/epicfight/api/collider/OBBCollider;";
    private static final String MAP = "Lcom/google/common/collect/RangeMap;";
    private static final String ORIGINAL = "stannum$initialRanks";

    private CombatLookupPatcher() {}

    static boolean projectionCompatible(BytecodeProbe probe) {
        var vec = probe.findClass("net.minecraft.world.phys.Vec3");
        return projection(probe.findClass(OBB), false)
                && original(method(probe.findClass("yesman.epicfight.api.utils.math.MathUtils"), "projectVector",
                "(" + VEC + VEC + ")" + VEC), "7ff49d13d76d8d14f8f544cd")
                && original(method(vec, "m_82526_", "(" + VEC + ")D"), "784401f95cfcedbc62fa2a81")
                && original(method(vec, "m_82490_", "(D)" + VEC), "9accbaae4fcd63871eb3ef5c")
                && original(method(vec, "m_82553_", "()D"), "1c93d062491db87ce464f8e3");
    }

    static boolean projection(ClassNode node, boolean apply) {
        var m = method(node, "checkSeparateAxisOverlap", "(" + VEC + VEC + BOX + BOX + ")Z");
        if (!original(m, "f5ab0f9478b52972ee5ee871")
                || !original(method(node, "isCollide", "(" + BOX + ")Z"), "25c8e64f7e234dfa45249b7f")) return false;
        if (!apply) return true;
        var fast = new MethodNode();
        var original = new Label();
        for (int slot = 2; slot <= 3; slot++) {
            fast.visitVarInsn(ALOAD, slot);
            fast.visitJumpInsn(IFNULL, original);
        }
        fast.visitVarInsn(ALOAD, 0);
        fast.visitVarInsn(ALOAD, 1);
        for (int slot = 2; slot <= 3; slot++) {
            fast.visitVarInsn(ALOAD, slot);
            fast.visitFieldInsn(GETFIELD, node.name, "rotatedVertices", "[" + VEC);
        }
        fast.visitMethodInsn(INVOKESTATIC, "io/github/stannummc/stannum/compat/EpicFightProjection", "overlap",
                "(" + VEC + VEC + "[" + VEC + "[" + VEC + ")I", false);
        Label unsupported = new Label();
        fast.visitInsn(DUP);
        fast.visitJumpInsn(IFLT, unsupported);
        fast.visitInsn(IRETURN);
        fast.visitLabel(unsupported);
        fast.visitInsn(POP);
        fast.visitLabel(original);
        m.instructions.insert(fast.instructions);
        m.maxStack = Math.max(m.maxStack, 4);
        return true;
    }

    static boolean rank(ClassNode node, boolean apply) {
        if (node == null || !RANKS.equals(node.name.replace('/', '.'))) return false;
        var m = method(node, "getRankFromLevel", "(F)L" + node.name + ";");
        var init = method(node, "<clinit>", "()V");
        if (!original(m, "1e8bddfce7a215ed30bc8a0e") || !original(init, "fadfb49ca73308b0a4b44046")
                || node.fields.stream().anyMatch(f -> f.name.equals(ORIGINAL))) return false;
        if (!apply) return true;
        // In 1.1.23 the table can be reassigned. Compare the actual single read with the built immutable map.
        node.fields.add(new FieldNode(ACC_PRIVATE | ACC_STATIC | ACC_FINAL | ACC_SYNTHETIC, ORIGINAL, MAP, null, null));
        var store = of(init).code()[130];
        init.instructions.insertBefore(store, new InsnNode(DUP));
        init.instructions.insertBefore(store, new FieldInsnNode(PUTSTATIC, node.name, ORIGINAL, MAP));
        var fast = new MethodNode();
        var original = new Label();
        fast.visitInsn(DUP);
        fast.visitJumpInsn(IFNULL, original);
        fast.visitInsn(DUP);
        fast.visitFieldInsn(GETSTATIC, node.name, ORIGINAL, MAP);
        fast.visitJumpInsn(IF_ACMPNE, original);
        fast.visitInsn(POP);
        emitRank(fast, node.name, 0, 8);
        fast.visitLabel(original);
        m.instructions.insert(of(m).code()[0], fast.instructions);
        m.maxStack = Math.max(m.maxStack, 3);
        return true;
    }

    private static final String[] NAMES = {"NONE", "D", "C", "B", "A", "S", "SS", "SSS"};
    private static final float[] CUTS = {1f, 2f, 3f, 4f, 5f, 5.25f, 5.5f};

    private static void emitRank(MethodNode m, String owner, int start, int end) {
        if (end - start == 1) {
            m.visitFieldInsn(GETSTATIC, owner, NAMES[start], "L" + owner + ";");
            m.visitInsn(ARETURN);
            return;
        }
        int mid = (start + end) / 2;
        var upper = new Label();
        m.visitVarInsn(FLOAD, 0);
        m.visitLdcInsn(CUTS[mid - 1]);
        m.visitInsn(FCMPG); // just like Float.compare, NaN reaches SSS
        m.visitJumpInsn(IFGE, upper);
        emitRank(m, owner, start, mid);
        m.visitLabel(upper);
        emitRank(m, owner, mid, end);
    }
}
