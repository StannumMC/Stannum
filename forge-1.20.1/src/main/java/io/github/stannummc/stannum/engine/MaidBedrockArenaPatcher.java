package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import static org.objectweb.asm.Opcodes.*;

/**
 * Bytecode contract verifier and zero-CallbackInfo ASM patcher for Touhou Little Maid /
 * SimpleBedrockModel {@code com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockPart#compile}.
 */
public final class MaidBedrockArenaPatcher {
    public static final String PROPERTY = "stannum.maidNativeArena";
    public static final String TARGET =
            "com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockPart";
    public static final String MIXIN =
            "io.github.stannummc.stannum.mixin.maid.MaidBedrockPartArenaMixin";

    private static final String TARGET_INTERNAL = TARGET.replace('.', '/');
    private static final String HELPER = "io/github/stannummc/stannum/compat/PackedMaidBedrockGeometry";
    private static final String CUBE_CLASS =
            "com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockCube";
    private static final String CUBE_BOX_CLASS =
            "com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockCubeBox";
    private static final String CUBE_PER_FACE_CLASS =
            "com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockCubePerFace";
    private static final String SODIUM_PREFIX =
            "com.github.tartaricacid.simplebedrockmodel.client.compat.sodium.SodiumBedrockCube";
    // Touhou Little Maid 1.5.2 and 1.5.3 share these compile bodies.
    private static final String PART_SHAPE = "8ab5965de31e99b4d4ea8a0f9854f6e3bf7103a0a5588f22e7f62bb1c2ba2c5c";
    private static final String BOX_SHAPE = "3d15a22f9cce1cd288d2ed76d9530966b00c4635969315503629053c8b3d502c";
    private static final String PER_FACE_SHAPE = "81162ca371fd52b687c5be412d35f434ae0039aa110baa994283b7af0bf9555e";
    private static final String SODIUM_BOX_SHAPE = "6e8b45dae0b49f660001eec1859fc7bdf4e3654d791307aa017e937459d587c8";
    private static final String SODIUM_PER_FACE_SHAPE = "5ec98d713b00f3afb8ab880018fbefac09d8824e3a8c2ecade9f725afc57a8cf";

    private static final String COMPILE_METHOD = "compile";
    private static final String COMPILE_DESC =
            "(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;"
                    + "Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V";
    private static final String CUBE_COMPILE_DESC =
            "(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;"
                    + "[Lorg/joml/Vector3f;"
                    + "Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V";
    private static final String HELPER_METHOD = "compilePart";
    private static final String HELPER_DESC =
            "(L" + TARGET_INTERNAL + ";"
                    + "Lcom/mojang/blaze3d/vertex/PoseStack$Pose;"
                    + "Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)Z";

    private MaidBedrockArenaPatcher() {}

    public static boolean matches(BytecodeProbe probe) {
        if (probe == null) {
            return false;
        }
        return probe.hasClass("net.caffeinemc.mods.sodium.api.vertex.format.common.ModelVertex")
                && probe.hasField(TARGET, "cubes", "Lit/unimi/dsi/fastutil/objects/ObjectList;")
                && probe.hasField(CUBE_CLASS, "VERTEX_ORDER", "[[I")
                && probe.hasField(CUBE_BOX_CLASS, "x", "F")
                && probe.hasField(CUBE_BOX_CLASS, "y", "F")
                && probe.hasField(CUBE_BOX_CLASS, "z", "F")
                && probe.hasField(CUBE_BOX_CLASS, "width", "F")
                && probe.hasField(CUBE_BOX_CLASS, "height", "F")
                && probe.hasField(CUBE_BOX_CLASS, "depth", "F")
                && probe.hasField(CUBE_BOX_CLASS, "uvs", "[F")
                && probe.hasField(CUBE_BOX_CLASS, "uvOrder", "[[I")
                && probe.hasField(CUBE_PER_FACE_CLASS, "x", "F")
                && probe.hasField(CUBE_PER_FACE_CLASS, "y", "F")
                && probe.hasField(CUBE_PER_FACE_CLASS, "z", "F")
                && probe.hasField(CUBE_PER_FACE_CLASS, "width", "F")
                && probe.hasField(CUBE_PER_FACE_CLASS, "height", "F")
                && probe.hasField(CUBE_PER_FACE_CLASS, "depth", "F")
                && probe.hasField(CUBE_PER_FACE_CLASS, "uvs", "[[F")
                && probe.hasField(CUBE_PER_FACE_CLASS, "emptyFacesMask", "I")
                && matchesCube(probe.findClass(CUBE_BOX_CLASS), BOX_SHAPE)
                && matchesCube(probe.findClass(CUBE_PER_FACE_CLASS), PER_FACE_SHAPE)
                && matchesCube(probe.findClass(SODIUM_PREFIX + "Box"), SODIUM_BOX_SHAPE)
                && matchesCube(probe.findClass(SODIUM_PREFIX + "PerFace"), SODIUM_PER_FACE_SHAPE)
                && matchesBedrockPart(probe.findClass(TARGET));
    }

    public static boolean matchesBedrockPart(ClassNode node) {
        if (node == null || !TARGET_INTERNAL.equals(node.name)) {
            return false;
        }
        MethodNode compile = findMethod(node, COMPILE_METHOD, COMPILE_DESC);
        if (compile == null || (compile.access & (ACC_ABSTRACT | ACC_STATIC)) != 0
                || !compile.tryCatchBlocks.isEmpty()) {
            return false;
        }
        return callsHelper(compile) || PART_SHAPE.equals(NativeKernelPatcher.shape(node, compile));
    }

    private static boolean matchesCube(ClassNode node, String shape) {
        MethodNode compile = node == null ? null : findMethod(node, COMPILE_METHOD, CUBE_COMPILE_DESC);
        return compile != null && compile.tryCatchBlocks.isEmpty()
                && shape.equals(NativeKernelPatcher.shape(node, compile));
    }

    public static boolean patchBedrockPart(ClassNode node) {
        if (!matchesBedrockPart(node)) {
            return false;
        }
        MethodNode compile = findMethod(node, COMPILE_METHOD, COMPILE_DESC);
        if (compile == null) {
            return false;
        }
        if (callsHelper(compile)) {
            return true;
        }

        LabelNode original = new LabelNode();
        InsnList prefix = new InsnList();
        prefix.add(new VarInsnNode(ALOAD, 0));
        prefix.add(new VarInsnNode(ALOAD, 1));
        prefix.add(new VarInsnNode(ALOAD, 2));
        prefix.add(new VarInsnNode(ILOAD, 3));
        prefix.add(new VarInsnNode(ILOAD, 4));
        prefix.add(new VarInsnNode(FLOAD, 5));
        prefix.add(new VarInsnNode(FLOAD, 6));
        prefix.add(new VarInsnNode(FLOAD, 7));
        prefix.add(new VarInsnNode(FLOAD, 8));
        prefix.add(new MethodInsnNode(INVOKESTATIC, HELPER, HELPER_METHOD, HELPER_DESC, false));
        prefix.add(new JumpInsnNode(IFEQ, original));
        prefix.add(new InsnNode(RETURN));
        prefix.add(original);
        prefix.add(new FrameNode(F_SAME, 0, null, 0, null));

        compile.instructions.insert(prefix);
        compile.maxStack = Math.max(compile.maxStack, 9);
        return true;
    }

    private static MethodNode findMethod(ClassNode node, String name, String desc) {
        for (MethodNode m : node.methods) {
            if (name.equals(m.name) && desc.equals(m.desc)) {
                return m;
            }
        }
        return null;
    }

    private static boolean callsHelper(MethodNode method) {
        for (var insn : method.instructions) {
            if (insn instanceof MethodInsnNode call
                    && call.getOpcode() == INVOKESTATIC
                    && HELPER.equals(call.owner)
                    && HELPER_METHOD.equals(call.name)
                    && HELPER_DESC.equals(call.desc)) {
                return true;
            }
        }
        return false;
    }
}
