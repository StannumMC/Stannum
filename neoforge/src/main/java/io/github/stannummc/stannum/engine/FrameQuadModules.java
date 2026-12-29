package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Handle;
import org.objectweb.asm.tree.*;
import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static io.github.stannummc.stannum.engine.RenderTarget.method;
import static org.objectweb.asm.Opcodes.*;

final class FrameQuadModules {
    private static final String HELPER = "io/github/stannummc/stannum/compat/FrameQuadLayers";
    private static final String MIXIN = "ca.fxco.moreculling.mixin.renderers.ModelBlockRenderer_cullMixin";
    private static final String RENDER = "moreculling$renderQuadsForFaces";
    private static final String DIRECTION = "Lnet/minecraft/core/Direction;";
    private static final String DESC = "(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lcom/mojang/blaze3d/vertex/VertexConsumer;"
            + "FFFFLjava/util/List;II[" + DIRECTION + ")V";

    private FrameQuadModules() {}

    static MixinModule framedBlocks() {
        var frame = new RenderTarget("xfacthd.framedblocks.client.model.FramedDoubleBlockModel", FrameQuadModules::layers);
        return MixinModule.forMod("framedblocks_quads", "framedblocks", "FramedBlocks double models", "framedblocks")
                .anchors(frame.owner())
                .patch("DoubleFrameQuadsMixin", "stannum.doubleFrameQuads", p -> frame.matches(p)
                        && MixinModules.matchesBody(p, "net.neoforged.neoforge.common.util.ConcatenatedListView", "of",
                        "8095fa89865f3d7665dac70eacf0de1ccc56cca240f52509ab1f2fd9a1e15640"), frame::patch)
                .build();
    }

    private static Runnable layers(ClassNode node) {
        var m = method(node, "getQuads", "(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/Direction;"
                + "Lnet/minecraft/util/RandomSource;Lnet/neoforged/neoforge/client/model/data/ModelData;"
                + "Lnet/minecraft/client/renderer/RenderType;)Ljava/util/List;",
                "8019587b59a30e6b50a7b216bbcac269c6d238d4409e854e66d22de7672503b7");
        if (m == null) return null;
        return () -> {
            // Slot 10 can hold the first list itself until both visible sides are ready.
            var code = BytecodeInstructions.of(m).code();
            var ins = m.instructions;
            ins.set(code[44], new InsnNode(ACONST_NULL));
            for (int i : new int[]{45, 46, 47, 54}) ins.remove(code[i]);
            ins.insertBefore(code[67], new VarInsnNode(ILOAD, 9));
            ins.set(code[67], new MethodInsnNode(INVOKESTATIC, HELPER, "left", "(Ljava/util/List;Z)Ljava/util/List;", false));
            ins.set(code[68], new VarInsnNode(ASTORE, 10));
            ins.insertBefore(code[85], new VarInsnNode(ILOAD, 8));
            ins.set(code[85], new MethodInsnNode(INVOKESTATIC, HELPER, "right",
                    "(Ljava/util/List;Ljava/util/List;Z)Ljava/util/List;", false));
            ins.set(code[86], new VarInsnNode(ASTORE, 10));
        };
    }

    static MixinModule culling() {
        var frame = new RenderTarget("net.minecraft.client.renderer.block.ModelBlockRenderer", FrameQuadModules::filter);
        return MixinModule.forMod("moreculling_frame", "moreculling", "More Culling frame faces", "moreculling")
                .anchors(MIXIN)
                .optInPatch("FrameFaceFilterMixin", "stannum.frameFaceFilter", p -> {
                    var mixin = p.findClass(MIXIN);
                    return mixin != null && p.findMod("entity_model_features") == null
                            && !p.hasClass("traben.entity_model_features.EMF") && p.hasClass(frame.owner())
                            && filter(mixin) != null;
                }, frame::patch)
                .build();
    }

    private static Runnable filter(ClassNode node) {
        for (var m : node.methods) {
            if (!m.name.equals(RENDER) || !m.desc.equals(DESC) || !m.tryCatchBlocks.isEmpty()) continue;
            var graph = BytecodeInstructions.of(m);
            var code = graph.code();
            if (code.length != 32 || !graph.matches(13, List.of(variable(ALOAD, 10),
                    member(INVOKESTATIC, "java/util/Arrays", "stream", "([Ljava/lang/Object;)Ljava/util/stream/Stream;"),
                    variable(ALOAD, 13), opcode(INVOKEDYNAMIC), member(INVOKEINTERFACE, "java/util/stream/Stream",
                    "anyMatch", "(Ljava/util/function/Predicate;)Z"), opcode(IFEQ)))) return null;
            var lambda = (InvokeDynamicInsnNode) code[16];
            if (!LAMBDA_METAFACTORY.equals(lambda.bsm) || lambda.bsmArgs.length != 3
                    || !(lambda.bsmArgs[1] instanceof Handle h) || h.getTag() != H_INVOKESTATIC
                    || !node.name.equals(h.getOwner()) || !h.getDesc().equals("(" + DIRECTION + DIRECTION + ")Z")
                    || method(node, h.getName(), h.getDesc(),
                    "ed0a90a83d925ebfead0444161d5e6d6b7b9c279db763c500576db30821c9fb6") == null) return null;
            return () -> {
                m.instructions.remove(code[14]);
                m.instructions.remove(code[16]);
                m.instructions.set(code[17], new MethodInsnNode(INVOKESTATIC, HELPER, "contains",
                        "([Ljava/lang/Object;Ljava/lang/Object;)Z", false));
            };
        }
        return null;
    }
}
