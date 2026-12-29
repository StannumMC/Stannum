package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import java.util.List;
import static io.github.stannummc.stannum.engine.MixinModules.matchesBody;
import static org.objectweb.asm.Opcodes.*;

final class SkinLayerModules {
    private static final String MODEL = "dev.tr7zw.skinlayers.render.CustomizableModelPart";
    private static final String API = "dev.tr7zw.skinlayers.api.";
    private static final String TRANSFORM = "dev/tr7zw/skinlayers/api/MeshTransformer";
    private static final String ARGS = "(Lnet/minecraft/client/model/geom/ModelPart;Lcom/mojang/blaze3d/vertex/PoseStack$Pose;"
            + "Lcom/mojang/blaze3d/vertex/VertexConsumer;III";
    private static final String FAST = "stannum$compactSkinVertices";
    private static final String OPTION = "stannum.compactSkinVertices";

    private SkinLayerModules() {}

    static MixinModule module() {
        var mesh = new RenderTarget(MODEL, SkinLayerModules::vertices);
        return MixinModule.forMod("skinlayers_compact", "skinlayers", "3D Skin Layers compact vertices", "skinlayers3d")
                .anchors(MODEL)
                .optInGroup(List.of("StandardSkinBufferMixin"), List.of(OPTION), OPTION, p -> mesh.matches(p) && standard(p))
                .optInPatch("CompactSkinVerticesMixin", OPTION, p -> mesh.matches(p) && standard(p), mesh::patch)
                .build();
    }

    private static boolean standard(BytecodeProbe p) {
        for (String mod : List.of("iris", "oculus", "physicsmod", "acceleratedrendering", "embeddium", "sodium", "immediatelyfast")) {
            if (p.findMod(mod) != null) return false;
        }
        return matchesBody(p, API + "MeshTransformerProvider", "<clinit>,lambda$static$0",
                "0ea8a538cb2b79a37ee2f0e7f4ea8fec4bb56885b49f06ed733b06a6fdcd263a")
                && matchesBody(p, API + "MeshTransformer$1", "transform",
                "d1d9bc00db008f5a5ddab978a31abaf2cca9f73fc3b115a853de7550d791cea1")
                && matchesBody(p, API + "SkinLayersAPI", "getMeshTransformerProvider,<clinit>",
                "c9d4b1ac3b26472d197e424b1b29e260e537ec3b426273a8ad6335d162015673")
                && matchesBody(p, "dev.tr7zw.skinlayers.versionless.render.CustomModelPart", "<init>,compactCubes",
                "69b94d01f0cf44fd1f8d522078731b4ba8eb48c73859eca38620608f3294bb2a")
                && matchesBody(p, "com.mojang.blaze3d.vertex.VertexConsumer", "setOverlay,setLight",
                "ba748e4185ed65e2d2c6c55d9239bde017e4042fd68b8053e2ef2f49f1f69152")
                && matchesBody(p, "com.mojang.blaze3d.vertex.BufferBuilder",
                "<init>,addVertex,setColor,setNormal,setUv,setUv1,setUv2,beginVertex,beginElement,endLastVertex",
                "82bdaee86c06fb184bd555c8964a191ba1ec64bc5324205838a6dd5d481305e3");
    }

    private static Runnable vertices(ClassNode node) {
        var compile = RenderTarget.method(node, "compile", ARGS + ")V",
                "6290430153fe4098a3550e09cccccd0f3b044dc0bc7b273db658ebe8010a9352");
        if (compile == null || node.methods.stream().anyMatch(m -> m.name.equals(FAST))) return null;
        return () -> {
            var direct = RenderLocals.expanded(node, compile);
            var fallback = RenderLocals.expanded(node, compile);
            replaceWrites(direct);
            direct.name = FAST;
            direct.access = ACC_PRIVATE | ACC_SYNTHETIC;
            direct.desc = ARGS + "L" + TRANSFORM + ";Lorg/joml/Matrix4f;Lorg/joml/Matrix3f;)V";
            direct.localVariables = null;
            direct.signature = null;
            direct.maxStack = Math.max(12, direct.maxStack);
            dispatch(node, fallback, direct);
            node.methods.set(node.methods.indexOf(compile), fallback);
            node.methods.add(direct);
        };
    }

    private static void replaceWrites(MethodNode direct) {
        var body = direct.instructions;
        var code = BytecodeInstructions.of(direct).code();
        // The original prefix already prepared the transformer and matrices exactly once.
        while (body.getFirst() != code[10]) body.remove(body.getFirst());
        for (int index : new int[]{126, 130, 157, 161, 165}) {
            body.remove(code[index]);
            body.remove(code[index + 1]);
            body.remove(code[index + 2]);
        }
        body.set(code[174], new MethodInsnNode(INVOKEINTERFACE, "com/mojang/blaze3d/vertex/VertexConsumer",
                "addVertex", "(FFFIFFIIFFF)V", true));
        body.remove(code[175]);
    }

    private static void dispatch(ClassNode node, MethodNode checked, MethodNode direct) {
        var ops = BytecodeInstructions.of(checked).code();
        var prefix = new InsnList();
        prefix.add(new InsnNode(DUP));
        prefix.add(new VarInsnNode(ASTORE, 10));
        checked.instructions.insert(ops[0], prefix);
        var original = new LabelNode();
        var code = new InsnList();
        code.add(new VarInsnNode(ALOAD, 10));
        code.add(new FieldInsnNode(GETSTATIC, TRANSFORM + "Provider", "EMPTY_PROVIDER", "L" + TRANSFORM + "Provider;"));
        code.add(new JumpInsnNode(IF_ACMPNE, original));
        code.add(new VarInsnNode(ALOAD, 7));
        code.add(new FieldInsnNode(GETSTATIC, TRANSFORM, "EMPTY_TRANSFORMER", "L" + TRANSFORM + ";"));
        code.add(new JumpInsnNode(IF_ACMPNE, original));
        code.add(new VarInsnNode(ALOAD, 3));
        code.add(new VarInsnNode(ALOAD, 0));
        code.add(ops[14].clone(null));
        code.add(new VarInsnNode(ALOAD, 0));
        code.add(new FieldInsnNode(GETFIELD, node.name, "polygonAmount", "I"));
        code.add(new VarInsnNode(ALOAD, 0));
        code.add(ops[92].clone(null));
        code.add(new VarInsnNode(ALOAD, 8));
        code.add(new VarInsnNode(ALOAD, 9));
        code.add(new MethodInsnNode(INVOKESTATIC, "io/github/stannummc/stannum/compat/SkinVertexSink", "ready",
                "(Lcom/mojang/blaze3d/vertex/VertexConsumer;[FI[Lorg/joml/Vector4f;Lorg/joml/Matrix4f;Lorg/joml/Matrix3f;)Z", true));
        code.add(new JumpInsnNode(IFEQ, original));
        for (int i = 0; i <= 9; i++) code.add(new VarInsnNode(i >= 4 && i <= 6 ? ILOAD : ALOAD, i));
        code.add(new MethodInsnNode(INVOKESPECIAL, node.name, FAST, direct.desc, false));
        code.add(new InsnNode(RETURN));
        code.add(original);
        code.add(new FrameNode(F_NEW, 10, new Object[]{node.name, "net/minecraft/client/model/geom/ModelPart",
                "com/mojang/blaze3d/vertex/PoseStack$Pose", "com/mojang/blaze3d/vertex/VertexConsumer", INTEGER,
                INTEGER, INTEGER, TRANSFORM, "org/joml/Matrix4f", "org/joml/Matrix3f"}, 0, null));
        checked.instructions.insertBefore(ops[10], code);
        checked.maxStack = Math.max(10, checked.maxStack);
    }
}
