package io.github.stannummc.stannum.compat.oculus;

import de.odysseus.ithaka.digraph.Digraph;
import de.odysseus.ithaka.digraph.Digraphs;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class OculusRenderOrder {
    private OculusRenderOrder() {}

    public static <V> List<V> sort(Digraph<V> graph, boolean descending) {
        if (graph.getEdgeCount() != 0) return Digraphs.toposort(graph, descending);
        if (graph.getVertexCount() == 0) return Collections.emptyList();
        // With no edges, Ithaka DFS finishes each vertex in iterator order.
        List<V> order = new ArrayList<>(graph.getVertexCount());
        graph.vertices().forEach(order::add);
        if (!descending) Collections.reverse(order);
        return order;
    }
}
