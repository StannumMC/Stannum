package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Label;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.of;
import static io.github.stannummc.stannum.engine.GameplayGuards.exact;
import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class ModelInputPatcher {
    static final String HAT = "net.mehvahdjukaar.supplementaries.client.renderers.entities.models.HatStandModel";
    static final String FISH = "com.teammetallurgy.aquaculture.client.renderer.entity.AquaFishRenderer";
    static final String STACK = "com/mojang/blaze3d/vertex/PoseStack";
    private static final String POSE = "io/github/stannummc/stannum/compat/StandardHatPose";
    private static final String PART = "Lnet/minecraft/client/model/geom/ModelPart;";
    private static final String KEY = "net/minecraft/resources/ResourceLocation";
    private static final String PATH = "stannum$fishPath";
    private static final String PAIR = "[Ljava/lang/String;";

    private ModelInputPatcher() {}

    static boolean hatCompatible(BytecodeProbe p) {
        return hat(p.findClass(HAT), false) && stack(p.findClass(STACK), false);
    }

    static boolean stack(ClassNode node, boolean apply) {
        return original(method(node, "<init>", "()V"), "2f111bde1924aa7b7793cac3")
                && original(method(node, "m_252880_", "(FFF)V"), "400c70033dc33b88f8bf2084")
                && original(method(node, "m_252781_", "(Lorg/joml/Quaternionf;)V"), "8b0feebc67e05544818e5811")
                && original(method(node, "m_85841_", "(FFF)V"), "d0eab5ed010dce9d36978741")
                && !node.interfaces.contains(POSE) && (!apply || node.interfaces.add(POSE));
    }

    static boolean hat(ClassNode node, boolean apply) {
        var m = method(node, "setupAnim", "(Lnet/mehvahdjukaar/supplementaries/common/entities/HatStandEntity;FFFFF)V");
        if (!original(m, "777ed28c0d5b4e167a1d2d2d")
                || !original(method(node, "<init>", "(" + PART + ")V"), "5c8b824e6c2d0c16a8bc7cb2")
                || !original(method(node, "translateAndRotate", "(" + PART + "L" + STACK + ";)V"), "9b079a28f53a0b84963c3986")) return false;
        if (!apply) return true;
        var code = of(m).code();
        var fast = new MethodNode();
        Label original = new Label(), done = new Label();
        exact(fast, 0, node.name, original);
        fast.visitLdcInsn(Type.getObjectType(POSE));
        fast.visitLdcInsn(Type.getObjectType(STACK));
        fast.visitMethodInsn(INVOKEVIRTUAL, "java/lang/Class", "isAssignableFrom", "(Ljava/lang/Class;)Z", false);
        fast.visitJumpInsn(IFEQ, original);
        fast.visitVarInsn(ALOAD, 0);
        fast.instructions.add(code[49].clone(null));
        fast.visitVarInsn(ALOAD, 8);
        fast.visitMethodInsn(INVOKESTATIC, POSE, "transform", "(" + PART + "Lorg/joml/Vector4f;)V", true);
        fast.visitJumpInsn(GOTO, done);
        fast.visitLabel(original);
        for (int i = 43; i <= 57; i++) fast.instructions.add(code[i].clone(null));
        fast.visitLabel(done);
        m.instructions.insertBefore(code[43], fast.instructions);
        for (int i = 43; i <= 57; i++) m.instructions.remove(code[i]);
        return true;
    }

    static boolean fish(ClassNode node, boolean apply) {
        var m = method(node, "getTextureLocation", "(Lcom/teammetallurgy/aquaculture/entity/AquaFishEntity;)L" + KEY + ";");
        if (!original(m, "ea1cee76fd8f95e1249d15cd") || node.fields.stream().anyMatch(f -> f.name.equals(PATH))) return false;
        if (!apply) return true;
        var code = of(m).code();
        // Keep both strings in a single, immutable-after-publication pair. Every identifier still owns a new path.
        node.fields.add(new FieldNode(ACC_PRIVATE | ACC_TRANSIENT | ACC_VOLATILE | ACC_SYNTHETIC, PATH, PAIR, null, null));
        var fast = new MethodNode();
        Label original = new Label(), miss = new Label(), build = new Label(), done = new Label();
        exact(fast, 0, node.name, original);
        exact(fast, 2, KEY, original);
        fast.visitVarInsn(ALOAD, 0);
        fast.visitFieldInsn(GETFIELD, node.name, PATH, PAIR);
        fast.visitVarInsn(ASTORE, 3);
        for (int i = 7; i <= 11; i++) fast.instructions.add(code[i].clone(null));
        fast.visitVarInsn(ASTORE, 4);
        fast.visitVarInsn(ALOAD, 3);
        fast.visitJumpInsn(IFNULL, miss);
        fast.visitVarInsn(ALOAD, 3);
        fast.visitInsn(ICONST_0);
        fast.visitInsn(AALOAD);
        fast.visitVarInsn(ALOAD, 4);
        fast.visitMethodInsn(INVOKEVIRTUAL, "java/lang/String", "equals", "(Ljava/lang/Object;)Z", false);
        fast.visitJumpInsn(IFEQ, miss);
        fast.visitTypeInsn(NEW, "java/lang/String");
        fast.visitInsn(DUP);
        fast.visitVarInsn(ALOAD, 3);
        fast.visitInsn(ICONST_1);
        fast.visitInsn(AALOAD);
        fast.visitMethodInsn(INVOKESPECIAL, "java/lang/String", "<init>", "(Ljava/lang/String;)V", false);
        fast.visitJumpInsn(GOTO, build);
        fast.visitLabel(miss);
        fast.visitVarInsn(ALOAD, 4);
        fast.instructions.add(code[12].clone(null));
        fast.visitLabel(build);
        fast.visitInsn(DUP);
        fast.visitVarInsn(ASTORE, 5);
        fast.instructions.add(code[13].clone(null));
        fast.visitVarInsn(ALOAD, 3);
        fast.visitJumpInsn(IFNONNULL, done);
        fast.visitVarInsn(ALOAD, 4);
        fast.visitJumpInsn(IFNULL, done);
        fast.visitVarInsn(ALOAD, 0);
        fast.visitInsn(ICONST_2);
        fast.visitTypeInsn(ANEWARRAY, "java/lang/String");
        for (int i = 0; i < 2; i++) {
            fast.visitInsn(DUP);
            fast.visitInsn(ICONST_0 + i);
            fast.visitVarInsn(ALOAD, 4 + i);
            fast.visitInsn(AASTORE);
        }
        fast.visitFieldInsn(PUTFIELD, node.name, PATH, PAIR);
        fast.visitLabel(done);
        fast.visitInsn(ARETURN);
        fast.visitLabel(original);
        m.instructions.insertBefore(code[7], fast.instructions);
        m.maxLocals = Math.max(m.maxLocals, 6);
        m.maxStack = Math.max(m.maxStack, 7);
        return true;
    }
}
