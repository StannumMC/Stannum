package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Label;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.of;
import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class QuarkInputPatcher {
    private static final String CONTENT = "org.violetmoon.quark.content.";
    static final String TORTOISE = CONTENT + "mobs.entity.Toretoise";
    static final String SHIBA = CONTENT + "mobs.entity.Shiba";
    static final String BEES = CONTENT + "client.module.VariantAnimalTexturesModule$Client";
    private static final String LEVEL = "net/minecraft/world/level/Level";
    private static final String CHUNK = "net/minecraft/world/level/chunk/LevelChunk";
    private static final String POS = "net/minecraft/core/BlockPos";
    private static final String CURSOR = "L" + POS + "$MutableBlockPos;";
    private static final String VEC = "net/minecraft/world/phys/Vec3";
    private static final String HELPER = "io/github/stannummc/stannum/compat/QuarkInputs";

    private QuarkInputPatcher() {}

    static boolean scanCompatible(BytecodeProbe probe) {
        return scan(probe.findClass(TORTOISE), false) && read(probe.findClass(LEVEL), false)
                && read(probe.findClass(CHUNK), false)
                && probe.hasMethod(POS + "$MutableBlockPos", "m_7949_", "()L" + POS + ";");
    }

    static boolean read(ClassNode node, boolean apply) {
        if (node == null || !(LEVEL.equals(node.name) || CHUNK.equals(node.name))) return false;
        boolean level = LEVEL.equals(node.name);
        String marker = HELPER + (level ? "$WorldRead" : "$ChunkRead");
        return original(method(node, "m_8055_", "(L" + POS + ";)Lnet/minecraft/world/level/block/state/BlockState;"),
                level ? "75b700e29f3bdb7e30169833" : "0b9ef764049bab052d1f8bbd")
                && !node.interfaces.contains(marker) && (!apply || node.interfaces.add(marker));
    }

    static boolean scan(ClassNode node, boolean apply) {
        var m = method(node, "m_8119_", "()V");
        if (!original(m, "7b91d4043f3cea5fcce95fca")) return false;
        if (!apply) return true;
        var code = of(m).code();
        int cursor = m.maxLocals++;
        var setup = new MethodNode();
        Label fallback = new Label(), ready = new Label();
        GameplayGuards.exact(setup, 0, node.name, fallback);
        setup.visitVarInsn(ALOAD, 2);
        setup.visitMethodInsn(INVOKESTATIC, HELPER, "cursor", "(L" + LEVEL + ";)" + CURSOR, false);
        setup.visitJumpInsn(GOTO, ready);
        setup.visitLabel(fallback);
        setup.visitInsn(ACONST_NULL);
        setup.visitLabel(ready);
        setup.visitVarInsn(ASTORE, cursor);
        m.instructions.insert(code[228], setup.instructions);
        m.instructions.set(code[250], new VarInsnNode(ALOAD, cursor));
        m.instructions.remove(code[251]);
        m.instructions.set(code[255], new MethodInsnNode(INVOKESTATIC, HELPER, "position", "(" + CURSOR + "III)L" + POS + ";", false));
        // Only the state lookup borrows the coordinate. Moving piston callbacks retain an immutable position.
        m.instructions.insertBefore(code[269], new MethodInsnNode(INVOKEVIRTUAL, POS, "m_7949_", "()L" + POS + ";", false));
        return true;
    }

    static boolean shibaCompatible(BytecodeProbe probe) {
        var vec = probe.findClass(VEC);
        return shiba(probe.findClass(SHIBA), false)
                && original(method(vec, "<init>", "(DDD)V"), "95d3a48e95c65e8aa3c5f1ee")
                && original(method(vec, "m_82554_", "(L" + VEC + ";)D"), "7266df8039e8db355c4eff07");
    }

    static boolean shiba(ClassNode node, boolean apply) {
        var m = method(node, "hasLineOfSight", "(L" + POS + ";D)Z");
        if (!original(m, "583973061a4cd56fb15b5bfb")) return false;
        if (!apply) return true;
        var code = of(m).code();
        var fast = new MethodNode();
        int points = m.maxLocals;
        m.maxLocals += 12;
        // Evaluate the original getters and half-block offsets exactly once.
        for (int i = 0; i < 6; i++) {
            int start = i < 3 ? 2 + i * 2 : 12 + (i - 3) * 5;
            for (int j = 0; j < (i < 3 ? 2 : 5); j++) fast.instructions.add(code[start + j].clone(null));
            fast.visitVarInsn(DSTORE, points + i * 2);
        }
        for (int i = 0; i < 6; i++) fast.visitVarInsn(DLOAD, points + i * 2);
        fast.visitVarInsn(DLOAD, 2);
        fast.visitMethodInsn(INVOKESTATIC, HELPER, "outOfRange", "(DDDDDDD)Z", false);
        Label clip = new Label();
        fast.visitJumpInsn(IFEQ, clip);
        fast.visitInsn(ICONST_0);
        fast.visitInsn(IRETURN);
        fast.visitLabel(clip);
        for (int i = 0; i < 2; i++) {
            fast.visitTypeInsn(NEW, VEC);
            fast.visitInsn(DUP);
            for (int j = 0; j < 3; j++) fast.visitVarInsn(DLOAD, points + i * 6 + j * 2);
            fast.visitMethodInsn(INVOKESPECIAL, VEC, "<init>", "(DDD)V", false);
            fast.visitVarInsn(ASTORE, 4 + i);
        }
        m.instructions.insertBefore(code[0], fast.instructions);
        for (int i = 0; i < 37; i++) m.instructions.remove(code[i]);
        m.maxStack = Math.max(m.maxStack, 14);
        return true;
    }

    static boolean bees(ClassNode node, boolean apply) {
        var m = method(node, "getBeeTexture", "(Lnet/minecraft/world/entity/animal/Bee;)Lnet/minecraft/resources/ResourceLocation;");
        boolean old = original(m, "0a4776b286c366ad271dad66");
        if (!old && !original(m, "413d09b2705fd86ea07d7d93")) return false;
        if (!apply) return true;
        var code = of(m).code();
        m.instructions.remove(code[55]);
        m.instructions.set(code[56], new MethodInsnNode(INVOKESTATIC, HELPER, "wire", "(Ljava/lang/String;)Z", false));
        // 461 still obtains the default formatting locale. Only 462 explicitly uses ROOT.
        if (!old) {
            var path = new MethodNode();
            path.visitVarInsn(ALOAD, 8);
            path.visitVarInsn(ALOAD, 9);
            path.visitMethodInsn(INVOKESTATIC, HELPER, "beePath", "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", false);
            m.instructions.insertBefore(code[101], path.instructions);
            for (int i = 101; i <= 113; i++) m.instructions.remove(code[i]);
        }
        return true;
    }
}
