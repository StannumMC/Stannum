package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.RenderTarget.method;
import static org.objectweb.asm.Opcodes.INVOKESTATIC;

final class RenderGraphModules {
    private static final String MANAGER = "net.irisshaders.batchedentityrendering.impl.ordering.GraphTranslucencyRenderOrderManager";
    private static final String BASE = "de.odysseus.ithaka.digraph.";
    private static final String GRAPH = "Lde/odysseus/ithaka/digraph/MapDigraph";
    private static final String FAS = "Lde/odysseus/ithaka/digraph/util/fas/FeedbackArcSet";

    private RenderGraphModules() {}

    static MixinModule module(String mod) {
        var reset = new RenderTarget(MANAGER, RenderGraphModules::reset);
        return MixinModule.forMod(mod + "_graph", "oculus", "Shader render graphs", mod)
                .anchors(MANAGER)
                .mixin("KnownFeedbackConsumerMixin", "stannum.irisEmptyFeedback", RenderGraphModules::emptyConsumer)
                .patch("DefaultGraphFactoryMixin", "stannum.irisDefaultGraphFactory",
                        p -> reset.matches(p) && factory(p), reset::patch)
                .build();
    }

    private static boolean emptyConsumer(BytecodeProbe probe) {
        var manager = probe.findClass(MANAGER);
        var set = probe.findClass(BASE + "util.fas.FeedbackArcSet");
        var graphs = probe.findClass(BASE + "Digraphs");
        return manager != null && set != null && graphs != null
                && method(manager, "getRenderOrder", "()Ljava/util/List;",
                "67d6cb8882bebd89149d74c314506d2382a99e0ddcc731c0be5851c1daad4f67") != null
                && method(set, "empty", "(" + FAS + "Policy;)" + FAS + ";",
                "1b98ac01f61ddf1e1cd739799b09fd3a8e02d446b8d957ece681c0fe1c1a287c") != null
                && method(graphs, "emptyDigraph", "()Lde/odysseus/ithaka/digraph/DoubledDigraph;",
                "f1c2e9fa4730941215a7dff999b40a866a89d9a329e3291ca480501be5010e44") != null;
    }

    private static boolean factory(BytecodeProbe probe) {
        var graph = probe.findClass(BASE + "MapDigraph");
        return graph != null && method(graph, "<init>", "()V",
                "0264d64a315851242bb42c1242a94048e245f4a4ec650a4fa991c140b143a385") != null
                && method(graph, "<init>", "(Ljava/util/Comparator;Ljava/util/Comparator;)V",
                "7251b81222cbb26d38e0a4880f752a0ef6a9a6477d05ceeb0334bd34b458bdc2") != null
                && method(graph, "getDefaultDigraphFactory", "()Lde/odysseus/ithaka/digraph/DigraphFactory;",
                "406f8e68bcdccf65ff4f0d85ceaae8075f7f661b522455f15a579015f9e35c06") != null
                && method(graph, "lambda$getMapDigraphFactory$0",
                "(" + GRAPH + "$VertexMapFactory;" + GRAPH + "$EdgeMapFactory;)" + GRAPH + ";",
                "f34da8c756db15acf54f561994696b260c740e247435924d2b750210b35d59b1") != null;
    }

    private static Runnable reset(ClassNode node) {
        var all = method(node, "reset", "()V", "36c44f7090e884947b72e7bc5bd889f9a4d31f4de97641d97abaea541d7b22d9");
        var one = method(node, "resetType", "(Lnet/irisshaders/batchedentityrendering/impl/TransparencyType;)V",
                "a5ce68eb8b6aee575c0d2e1ed9361d209ca5b6d403bcba19f3a0360a18690961");
        if (all == null || one == null) return null;
        return () -> {
            freshGraph(all, 20);
            freshGraph(one, 3);
        };
    }

    private static void freshGraph(MethodNode method, int start) {
        var code = BytecodeInstructions.of(method).code();
        method.instructions.remove(code[start]);
        method.instructions.remove(code[start + 1]);
        method.instructions.set(code[start + 2], new MethodInsnNode(INVOKESTATIC,
                "io/github/stannummc/stannum/compat/oculus/RenderOrderAssets", "fresh", "()" + GRAPH + ";", false));
    }
}
