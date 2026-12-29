package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Label;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.of;
import static io.github.stannummc.stannum.engine.GameplayGuards.exact;
import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class EpicFightPatcher {
    static final String POSE = "yesman.epicfight.api.animation.Pose";
    static final String TRANSFORM = "yesman.epicfight.api.animation.JointTransform";
    private static final String JOINT = "yesman/epicfight/api/animation/Joint";
    private static final String MATH = "yesman/epicfight/api/utils/math/";
    private static final String MATRIX = MATH + "OpenMatrix4f";
    private static final String M = "L" + MATRIX + ";";
    private static final String T = "L" + JOINT + "Transform;";
    private static final String V = "L" + MATH + "Vec3f;";
    private static final String MULTIPLY = "(" + M + M + M + ")" + M;
    private static final String READY = "stannum$matrixReady";
    private static final String ABSENT = "stannum$missingPose";
    private static final String OBJECT = "Ljava/lang/Object;";
    private static final int FLAGS = ACC_PRIVATE | ACC_STATIC | ACC_VOLATILE | ACC_SYNTHETIC;

    private EpicFightPatcher() {}

    static boolean poseCompatible(BytecodeProbe p) {
        var t = p.findClass(TRANSFORM);
        return pose(p.findClass(POSE), false)
                && original(method(t, "<init>", "(" + V + "Lorg/joml/Quaternionf;" + V + ")V"), "29eddd1bd53a98ee18097143")
                && original(method(t, "empty", "()" + T), "33b93422fe8d4a794e899f94");
    }

    static boolean pose(ClassNode node, boolean apply) {
        var m = method(node, "orElseEmpty", "(Ljava/lang/String;)" + T);
        if (!original(m, "86d7c54fbdcdc65483e7e4d0") || node.fields.stream().anyMatch(f -> ABSENT.equals(f.name))) return false;
        if (!apply) return true;
        var code = of(m).code();
        node.fields.add(new FieldNode(FLAGS, ABSENT, OBJECT, null, null));
        var fast = new MethodNode();
        var slow = new Label();
        var found = new Label();
        // Only publish the private sentinel after a successful execution of the original empty factory.
        fast.visitFieldInsn(GETSTATIC, node.name, ABSENT, OBJECT);
        fast.visitVarInsn(ASTORE, 2);
        fast.visitVarInsn(ALOAD, 2);
        fast.visitJumpInsn(IFNULL, slow);
        fast.visitVarInsn(ALOAD, 0);
        fast.instructions.add(code[1].clone(null));
        fast.visitVarInsn(ASTORE, 3);
        exact(fast, 3, "java/util/HashMap", slow);
        fast.visitVarInsn(ALOAD, 3);
        fast.visitVarInsn(ALOAD, 1);
        fast.visitVarInsn(ALOAD, 2);
        fast.instructions.add(code[4].clone(null));
        fast.visitInsn(DUP);
        fast.visitVarInsn(ALOAD, 2);
        fast.visitJumpInsn(IF_ACMPNE, found);
        fast.visitInsn(POP);
        fast.instructions.add(code[3].clone(null));
        fast.visitInsn(ARETURN);
        fast.visitLabel(found);
        fast.instructions.add(code[5].clone(null)); // existing null must still return null
        fast.visitInsn(ARETURN);
        fast.visitLabel(slow);
        m.instructions.insert(fast.instructions);
        var publish = new MethodNode();
        var done = new Label();
        publish.visitFieldInsn(GETSTATIC, node.name, ABSENT, OBJECT);
        publish.visitJumpInsn(IFNONNULL, done);
        publish.visitTypeInsn(NEW, "java/lang/Object");
        publish.visitInsn(DUP);
        publish.visitMethodInsn(INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        publish.visitFieldInsn(PUTSTATIC, node.name, ABSENT, OBJECT);
        publish.visitLabel(done);
        m.instructions.insertBefore(code[6], publish.instructions);
        m.maxLocals = Math.max(m.maxLocals, 4);
        return true;
    }

    static boolean matrixCompatible(BytecodeProbe p) {
        var entry = p.findClass(MATH + "AnimationTransformEntry");
        var matrix = p.findClass(MATRIX);
        return matrix(p.findClass(TRANSFORM), false)
                && original(method(p.findClass(JOINT), "getLocalTransform", "()" + M), "43e7c44fa8fb6f9b836a8cf6")
                && original(method(entry, "<clinit>", "()V"), "a9ea0033177ee8899059851e")
                && original(method(entry, "<init>", "()V"), "6f3915fe45545c3c125b7ab6")
                && original(method(entry, "put", "(Ljava/lang/String;" + M + ")V"), "e52e4705d8b9b8060c206951")
                && original(method(entry, "put", "(Ljava/lang/String;" + M + "L" + MATH + "MatrixOperation;)V"),
                "5554c62d745fc088a7674ca9")
                && original(method(entry, "getResult", "()" + M), "16c8c9fc9f7397a6f1444560")
                && original(method(matrix, "<init>", "()V"), "dbb03dd857600f602aeb0e92")
                && original(method(matrix, "<init>", "(" + M + ")V"), "2cb32806ede3833c4388cbe1")
                && original(method(matrix, "mul", MULTIPLY), "bc4fde4d57fc3a1d7bd45f4d");
    }

    static boolean matrix(ClassNode node, boolean apply) {
        var m = method(node, "getAnimationBoundMatrix", "(L" + JOINT + ";" + M + ")" + M);
        if (!original(m, "faa6f194473d5b77d0e5c950")
                || !original(method(node, "toMatrix", "()" + M), "f0ef3cd87291cc853ed6e387")
                || node.fields.stream().anyMatch(f -> READY.equals(f.name))) return false;
        if (!apply) return true;
        var code = of(m).code();
        node.fields.add(new FieldNode(FLAGS, READY, "Z", null, null));
        var fast = new MethodNode();
        Label original = new Label(), unusualLocal = new Label();
        fast.visitFieldInsn(GETSTATIC, node.name, READY, "Z");
        fast.visitJumpInsn(IFEQ, original);
        exact(fast, 0, node.name, original);
        exact(fast, 1, JOINT, original);
        exact(fast, 2, MATRIX, original);
        fast.visitVarInsn(ALOAD, 0);
        fast.instructions.add(code[5].clone(null));
        fast.visitVarInsn(ASTORE, 3);
        exact(fast, 3, "java/util/HashMap", original);
        fast.visitVarInsn(ALOAD, 3);
        fast.visitMethodInsn(INVOKEINTERFACE, "java/util/Map", "isEmpty", "()Z", true);
        fast.visitJumpInsn(IFEQ, original);
        fast.visitVarInsn(ALOAD, 0);
        fast.instructions.add(code[34].clone(null)); // animation before local, as in the two put calls
        fast.visitVarInsn(ASTORE, 4);
        fast.visitVarInsn(ALOAD, 1);
        fast.instructions.add(code[40].clone(null));
        fast.visitVarInsn(ASTORE, 5);
        exact(fast, 5, MATRIX, unusualLocal);
        fast.visitTypeInsn(NEW, MATRIX);
        fast.visitInsn(DUP);
        fast.visitMethodInsn(INVOKESPECIAL, MATRIX, "<init>", "()V", false);
        fast.visitVarInsn(ASTORE, 3);
        // Start from identity even for the first product. Copying the parent differs for infinities.
        for (int slot : new int[]{2, 5, 4}) {
            fast.visitVarInsn(ALOAD, 3);
            fast.visitVarInsn(ALOAD, slot);
            fast.visitVarInsn(ALOAD, 3);
            fast.visitMethodInsn(INVOKESTATIC, MATRIX, "mul", MULTIPLY, false);
            fast.visitInsn(POP);
        }
        fast.visitVarInsn(ALOAD, 3);
        fast.visitInsn(ARETURN);
        // Null or nonstandard local matrix. Run the actual table operations with the two values already read.
        fast.visitLabel(unusualLocal);
        for (int i = 0; i < 4; i++) fast.instructions.add(code[i].clone(null));
        for (int i = 31; i <= 48; i++) {
            if (i == 33 || i == 39) {
                fast.visitVarInsn(ALOAD, i == 33 ? 4 : 5);
                i++;
            } else fast.instructions.add(code[i].clone(null));
        }
        fast.visitLabel(original);
        m.instructions.insert(fast.instructions);
        m.instructions.insertBefore(code[48], new InsnNode(ICONST_1));
        m.instructions.insertBefore(code[48], new FieldInsnNode(PUTSTATIC, node.name, READY, "Z"));
        return true;
    }
}
