package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Label;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.of;
import static io.github.stannummc.stannum.engine.GameplayGuards.exact;
import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class CuboidFacePatcher {
    static final String RENDERER = "com.moepus.flerovium.functions.FastEntityRenderer";
    private static final String MODEL = "me/jellysquid/mods/sodium/client/render/immediate/model/ModelCuboid";
    private static final String CUBE = "L" + MODEL + ";";
    private static final String POSE = "Lcom/mojang/blaze3d/vertex/PoseStack$Pose;";
    private static final String WRITER = "Lnet/caffeinemc/mods/sodium/api/vertex/buffer/VertexBufferWriter;";
    private static final String HOOK = "io/github/stannummc/stannum/compat/CuboidFaces";
    private static final String MASK = "stannum$drawFaces";
    private static final String EMIT = "stannum$visibleUVs";

    private CuboidFacePatcher() {}

    static boolean compatible(BytecodeProbe p) {
        var math = p.findClass("com.moepus.flerovium.functions.MathUtil");
        return renderer(p.findClass(RENDERER), false)
                && model(p.findClass(MODEL.replace('/', '.')), false)
                && pose(p.findClass("com.mojang.blaze3d.vertex.PoseStack$Pose"), false)
                && original(method(p.findClass("org.joml.Matrix4f"), "m32", "()F"), "c827f77b120f4d495eb57339")
                && original(method(math, "compose", "(II)J"), "101f8a3185becfcd9e09021d")
                && original(method(math, "<clinit>", "()V"), "8015f1dcd75e2a8b1020f88f");
    }

    static boolean pose(ClassNode node, boolean apply) {
        String marker = HOOK + "$PlainPose";
        if (!original(method(node, "m_252922_", "()Lorg/joml/Matrix4f;"), "d805883e1d287009178f1b25")
                || !original(method(node, "m_252943_", "()Lorg/joml/Matrix3f;"), "929cc2200c1d9dcdb98423fc")
                || node.interfaces.contains(marker)) return false;
        if (apply) node.interfaces.add(marker);
        return true;
    }

    static boolean model(ClassNode node, boolean apply) {
        if (!original(method(node, "shouldDrawFace", "(I)Z"), "f2c890aa38ce3b955d5fbdb3")
                || node.fields.stream().noneMatch(f -> f.name.equals("faces") && f.desc.equals("I")
                && f.access == (ACC_PRIVATE | ACC_FINAL))
                || method(node, MASK, "()I") != null || node.interfaces.contains(HOOK)) return false;
        if (!apply) return true;
        node.interfaces.add(HOOK);
        var mask = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC, MASK, "()I", null, null);
        mask.visitVarInsn(ALOAD, 0);
        mask.visitFieldInsn(GETFIELD, MODEL, "faces", "I");
        mask.visitInsn(IRETURN);
        mask.visitMaxs(1, 1);
        node.methods.add(mask);
        return true;
    }

    static boolean renderer(ClassNode node, boolean apply) {
        var prepare = method(node, "prepareVertices", "(" + POSE + CUBE + "I)V");
        if (!original(prepare, "f894290cd021fec338174112")
                || !original(method(node, "<clinit>", "()V"), "40411f7a33bc591f1b0c7450")
                || !original(method(node, "emitQuads", "(" + CUBE + "II)I"), "6eedbd07381adcfed433dad8")
                || !original(method(node, "buildVertexTexCoord", "([JFFFF)V"), "034a9147da9c9ce90ea8b96d")
                || !original(method(node, "renderCuboids", "(" + POSE + WRITER + "[" + CUBE + "III)V"), "9c6e562bfd581e1d08e74033")
                || !original(method(node, "renderCuboidFast", "(" + POSE + WRITER + CUBE + "III)V"), "e8b4f4097362aafe6a944685")
                || method(node, EMIT, "(I" + CUBE + ")V") != null) return false;
        for (var m : node.methods) {
            if (m == prepare || m.name.equals("<clinit>") || m == method(node, "emitQuads", "(" + CUBE + "II)I")) continue;
            for (var n : m.instructions) {
                if (n instanceof FieldInsnNode f && f.name.equals("VERTEX_TEXTURES") && f.owner.equals(node.name)) return false;
            }
        }
        if (!apply) return true;
        var code = of(prepare).code();
        // Retain the original six sequences for unknown implementations. The guarded copy runs
        // only after Flerovium computes FACE, including its mirror, depth and NaN handling.
        var visible = new MethodNode(ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, EMIT, "(I" + CUBE + ")V", null, null);
        for (int face = 0; face < 6; face++) {
            var skip = new Label();
            visible.visitVarInsn(ILOAD, 0);
            visible.visitIntInsn(BIPUSH, 1 << face);
            visible.visitInsn(IAND);
            visible.visitJumpInsn(IFEQ, skip);
            for (int i = 0; i < 12; i++) visible.instructions.add(code[241 + face * 12 + i].clone(null));
            visible.visitLabel(skip);
        }
        visible.visitInsn(RETURN);
        visible.visitMaxs(5, 2);
        node.methods.add(visible);
        int mask = prepare.maxLocals++;
        var gate = new MethodNode();
        Label normal = new Label(), after = new Label();
        gate.visitInsn(ICONST_0);
        gate.visitVarInsn(ISTORE, mask);
        exact(gate, 1, MODEL, normal);
        gate.visitVarInsn(ALOAD, 1);
        gate.visitTypeInsn(INSTANCEOF, HOOK);
        gate.visitJumpInsn(IFEQ, normal);
        gate.visitVarInsn(ALOAD, 0);
        gate.visitVarInsn(ALOAD, 3);
        gate.instructions.add(code[325].clone(null));
        gate.visitMethodInsn(INVOKESTATIC, HOOK, "standard", "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)Z", true);
        gate.visitJumpInsn(IFEQ, normal);
        gate.visitVarInsn(ALOAD, 1);
        gate.visitTypeInsn(CHECKCAST, HOOK);
        gate.visitMethodInsn(INVOKEINTERFACE, HOOK, MASK, "()I", true);
        gate.visitVarInsn(ISTORE, mask);
        gate.visitJumpInsn(GOTO, after);
        gate.visitLabel(normal);
        for (int i = 241; i <= 312; i++) {
            gate.instructions.add(code[i].clone(null));
            prepare.instructions.remove(code[i]);
        }
        gate.visitLabel(after);
        prepare.instructions.insert(code[240], gate.instructions);
        for (int index : new int[]{318, 555}) {
            var finish = new MethodNode();
            var done = new Label();
            finish.visitVarInsn(ILOAD, mask);
            finish.visitJumpInsn(IFEQ, done);
            finish.visitVarInsn(ILOAD, mask);
            finish.visitFieldInsn(GETSTATIC, node.name, "FACE", "I");
            finish.visitInsn(IAND);
            finish.visitVarInsn(ALOAD, 1);
            finish.visitMethodInsn(INVOKESTATIC, node.name, EMIT, visible.desc, false);
            finish.visitLabel(done);
            prepare.instructions.insertBefore(code[index], finish.instructions);
        }
        return true;
    }
}
