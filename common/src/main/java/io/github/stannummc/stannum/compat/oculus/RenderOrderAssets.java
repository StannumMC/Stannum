package io.github.stannummc.stannum.compat.oculus;

import de.odysseus.ithaka.digraph.DigraphFactory;
import de.odysseus.ithaka.digraph.MapDigraph;
import de.odysseus.ithaka.digraph.util.fas.FeedbackArcSet;
import de.odysseus.ithaka.digraph.util.fas.FeedbackArcSetPolicy;

public final class RenderOrderAssets {
    private RenderOrderAssets() {}

    /** Installed only for a private, read-only consumer of the empty feedback set. */
    public interface VerifiedConsumer {}

    private static final class Empty {
        static final FeedbackArcSet<?> INSTANCE = FeedbackArcSet.empty(FeedbackArcSetPolicy.MIN_WEIGHT);
    }

    private static final class Factory {
        static final DigraphFactory<MapDigraph<Object>> INSTANCE = MapDigraph.getDefaultDigraphFactory();
    }

    @SuppressWarnings("unchecked")
    public static <V> FeedbackArcSet<V> empty(FeedbackArcSetPolicy policy) {
        return policy == FeedbackArcSetPolicy.MIN_WEIGHT ? (FeedbackArcSet<V>) Empty.INSTANCE : FeedbackArcSet.empty(policy);
    }

    public static MapDigraph<?> fresh() {
        return Factory.INSTANCE.create();
    }
}
