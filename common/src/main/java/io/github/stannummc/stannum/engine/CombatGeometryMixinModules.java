package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.of;
import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class CombatGeometryMixinModules {
    private static final String TARGET = "net.bettercombat.client.collision.OrientedBoundingBox";
    private static final String BOX = TARGET.replace('.', '/');
    private static final String OBB = "L" + BOX + ";";
    private static final String AABB = "Lnet/minecraft/world/phys/AABB;";
    private static final String VEC = "Lnet/minecraft/world/phys/Vec3;";
    private static final String HELPER = "io/github/stannummc/stannum/compat/CombatProjection";

    private CombatGeometryMixinModules() {}

    static List<MixinModule> all() {
        return List.of(MixinModule.forMod("bettercombat_geometry", "bettercombat", "Better Combat geometry", "bettercombat")
                .anchors(TARGET)
                .patch("BetterCombatProjectionMixin", "stannum.betterCombatProjection",
                        p -> projection(p.findClass(TARGET), false), n -> projection(n, true))
                .patch("BetterCombatCornersMixin", "stannum.betterCombatCorners",
                        p -> corners(p.findClass(TARGET), false), n -> corners(n, true))
                .build());
    }

    // 1.8.6 / 1.9.0 and 2.3.2 / 2.4.0 differ in mappings. Check all bypassed methods as one unit.
    private static boolean projection(ClassNode node, boolean apply) {
        var intersects = method(node, "intersects", "(" + AABB + ")Z");
        if (!original(intersects, "2ea0c51fe40b08aeac24767b") || !BOX.equals(node.name)) return false;
        boolean neo = original(method(node, "updateVertex", "()" + OBB), "fca78e163819ffc9f9ac6e31");
        if (!neo && !original(method(node, "updateVertex", "()" + OBB), "eff257bd524ce7711671ac71")) return false;
        if (!original(method(node, "<init>", "(" + AABB + ")V"),
                    neo ? "22205cbca239db04ba13efc1" : "40f894fb350150c7cee75257")
                || !original(method(node, "Intersects", "(" + OBB + OBB + ")Z"),
                    neo ? "59aaea4fa8abcc636ce47675" : "6380278757313f63c00f7a33")
                || !original(method(node, "Separated", "([" + VEC + "[" + VEC + VEC + ")Z"),
                    neo ? "7602865c215c5d1ebbe43773" : "f93302ede8280480502f77cd")) return false;
        if (!apply) return true;

        var slow = new LabelNode();
        var fast = exactBox(slow);
        for (String name : List.of("vertices", "scaledAxisX", "scaledAxisY", "scaledAxisZ")) {
            fast.add(new VarInsnNode(ALOAD, 0));
            fast.add(new FieldInsnNode(GETFIELD, BOX, name, name.equals("vertices") ? "[" + VEC : VEC));
        }
        fast.add(new VarInsnNode(ALOAD, 1));
        fast.add(new MethodInsnNode(INVOKESTATIC, HELPER, "intersects", "([" + VEC + VEC + VEC + VEC + AABB + ")I", false));
        var invalid = new LabelNode();
        fast.add(new InsnNode(DUP));
        fast.add(new JumpInsnNode(IFLT, invalid));
        fast.add(new InsnNode(IRETURN));
        fast.add(invalid);
        fast.add(new InsnNode(POP));
        fast.add(slow);
        intersects.instructions.insert(fast);
        intersects.maxStack = Math.max(intersects.maxStack, 5);
        return true;
    }

    private static InsnList exactBox(LabelNode fallback) {
        var guard = new InsnList();
        guard.add(new VarInsnNode(ALOAD, 0));
        guard.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
        guard.add(new LdcInsnNode(Type.getObjectType(BOX)));
        guard.add(new JumpInsnNode(IF_ACMPNE, fallback));
        return guard;
    }

    // The NeoForge attack box still calls updateVertex once. Never expose a shared final corner.
    private static boolean corners(ClassNode node, boolean apply) {
        var m = method(node, "updateVertex", "()" + OBB);
        if (!original(m, "fca78e163819ffc9f9ac6e31") || !BOX.equals(node.name)) return false;
        if (!apply) return true;
        var code = of(m).code();
        var original = new LabelNode();
        var done = new LabelNode();
        var fast = exactBox(original);
        for (String name : List.of("center", "scaledAxisX", "scaledAxisY", "scaledAxisZ")) {
            fast.add(new VarInsnNode(ALOAD, 0));
            fast.add(new FieldInsnNode(GETFIELD, BOX, name, VEC));
            fast.add(new MethodInsnNode(INVOKESTATIC, HELPER, "vanilla", "(" + VEC + ")Z", false));
            fast.add(new JumpInsnNode(IFEQ, original));
        }
        int z = m.maxLocals++, left = m.maxLocals++, right = m.maxLocals++;
        for (int i = 0; i < 8; i++) {
            int start = 114 + i * 13;
            int corner = i % 4;
            int side = corner == 0 || corner == 3 ? left : right;
            fast.add(code[start].clone(null)); // receiver for vertexN
            if (corner == 0) {
                copy(fast, code, start + 1, start + 6); // center ± Z
                fast.add(new InsnNode(DUP));
                fast.add(new VarInsnNode(ASTORE, z));
            } else if (corner == 1) fast.add(new VarInsnNode(ALOAD, z));
            if (corner < 2) {
                copy(fast, code, start + 6, start + 9); // ± X
                fast.add(new InsnNode(DUP));
                fast.add(new VarInsnNode(ASTORE, side));
            } else fast.add(new VarInsnNode(ALOAD, side));
            copy(fast, code, start + 9, start + 13); // ± Y and original field write
        }
        fast.add(new JumpInsnNode(GOTO, done));
        fast.add(original);
        m.instructions.insertBefore(code[114], fast);
        m.instructions.insertBefore(code[218], done);
        return true;
    }

    private static void copy(InsnList output, AbstractInsnNode[] code, int start, int end) {
        for (int i = start; i < end; i++) output.add(code[i].clone(null));
    }
}
