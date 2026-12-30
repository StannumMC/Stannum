package io.github.stannummc.stannum.mixin.oculus;

import de.odysseus.ithaka.digraph.Digraph;
import de.odysseus.ithaka.digraph.EdgeWeights;
import de.odysseus.ithaka.digraph.util.fas.FeedbackArcSet;
import de.odysseus.ithaka.digraph.util.fas.FeedbackArcSetPolicy;
import de.odysseus.ithaka.digraph.util.fas.FeedbackArcSetProvider;
import io.github.stannummc.stannum.compat.oculus.FeedbackReuse;
import io.github.stannummc.stannum.compat.oculus.OculusRenderOrder;
import io.github.stannummc.stannum.compat.oculus.RenderOrderAssets;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets = "net.irisshaders.batchedentityrendering.impl.ordering.GraphTranslucencyRenderOrderManager", remap = false)
abstract class RenderOrderMixin {
    @Redirect(method = "getRenderOrder()Ljava/util/List;", at = @At(value = "INVOKE", target =
            "Lde/odysseus/ithaka/digraph/util/fas/FeedbackArcSetProvider;getFeedbackArcSet(Lde/odysseus/ithaka/digraph/Digraph;Lde/odysseus/ithaka/digraph/EdgeWeights;Lde/odysseus/ithaka/digraph/util/fas/FeedbackArcSetPolicy;)Lde/odysseus/ithaka/digraph/util/fas/FeedbackArcSet;"))
    private <V> FeedbackArcSet<V> stannum$feedback(FeedbackArcSetProvider solver, Digraph<V> graph,
                                                   EdgeWeights<? super V> weights, FeedbackArcSetPolicy policy) {
        int edges = graph.getEdgeCount();
        if (edges >= 3 && weights == graph && policy == FeedbackArcSetPolicy.MIN_WEIGHT
                && this instanceof RenderOrderAssets.VerifiedConsumer) {
            return FeedbackReuse.solve(solver, graph, edges);
        }
        if (edges != 0) return solver.getFeedbackArcSet(graph, weights, policy);
        return this instanceof RenderOrderAssets.VerifiedConsumer
                ? RenderOrderAssets.empty(policy) : FeedbackArcSet.empty(policy);
    }

    @Redirect(method = "getRenderOrder()Ljava/util/List;", at = @At(value = "INVOKE", target =
            "Lde/odysseus/ithaka/digraph/Digraphs;toposort(Lde/odysseus/ithaka/digraph/Digraph;Z)Ljava/util/List;"))
    private <V> List<V> stannum$sort(Digraph<V> graph, boolean descending) {
        return OculusRenderOrder.sort(graph, descending);
    }
}
