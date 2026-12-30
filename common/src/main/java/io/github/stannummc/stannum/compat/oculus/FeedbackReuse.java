package io.github.stannummc.stannum.compat.oculus;

import de.odysseus.ithaka.digraph.Digraph;
import de.odysseus.ithaka.digraph.MapDigraph;
import de.odysseus.ithaka.digraph.util.fas.FeedbackArcSet;
import de.odysseus.ithaka.digraph.util.fas.FeedbackArcSetPolicy;
import de.odysseus.ithaka.digraph.util.fas.FeedbackArcSetProvider;
import de.odysseus.ithaka.digraph.util.fas.SimpleFeedbackArcSetProvider;
import it.unimi.dsi.fastutil.objects.Object2IntLinkedOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2IntMaps;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;

/** One immutable solver result per render thread. The caller still removes edges and sorts the live graph. */
public final class FeedbackReuse {
    private static final ThreadLocal<WeakReference<Snapshot<?>>> LAST = new ThreadLocal<>();
    private static volatile Access access;

    private FeedbackReuse() {}

    public static boolean enable() throws ReflectiveOperationException, IOException {
        if (!matchesSolver(FeedbackReuse.class.getClassLoader())) return false;
        var vertices = MapDigraph.class.getDeclaredField("vertexMapFactory");
        var edges = MapDigraph.class.getDeclaredField("edgeMapFactory");
        var table = MapDigraph.class.getDeclaredField("vertexMap");
        var executor = SimpleFeedbackArcSetProvider.class.getSuperclass().getDeclaredField("executor");
        if (!vertices.trySetAccessible() || !edges.trySetAccessible()
                || !table.trySetAccessible() || !executor.trySetAccessible()) return false;
        var fresh = RenderOrderAssets.fresh();
        access = new Access(vertices, edges, table, executor, vertices.get(fresh), edges.get(fresh));
        return true;
    }

    // The supported serial solver shuffles a local copy with a fixed seed. Unknown algorithms must run.
    private static boolean matchesSolver(ClassLoader loader) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException unavailable) {
            return false;
        }
        String fas = "util/fas/";
        for (String name : new String[]{"Digraphs", "MapDigraph", "MapDigraph$1", "MapDigraph$2",
                "MapDigraph$3", "MapDigraph$4", fas + "AbstractFeedbackArcSetProvider",
                fas + "AbstractFeedbackArcSetProvider$FeedbackTask", fas + "SimpleFeedbackArcSetProvider",
                fas + "SimpleFeedbackArcSetProvider$1", fas + "SimpleFeedbackArcSetProvider$1$1", fas + "FeedbackArcSet",
                "Digraph", "DigraphAdapter", "UnmodifiableDigraph", "MapDigraph$3$1", "MapDigraph$4$1"}) {
            try (var in = loader.getResourceAsStream("de/odysseus/ithaka/digraph/" + name + ".class")) {
                if (in == null) return false;
                digest.update(in.readAllBytes());
            }
        }
        return HexFormat.of().formatHex(digest.digest()).equals(
                "0980ee0dc375a3320087fe6e179bf44148ac5a7454f5929c63aa19b6fca84102");
    }

    private record Access(Field vertices, Field edges, Field table, Field executor,
                          Object vertexFactory, Object edgeFactory) {
        Map<?, ?> read(FeedbackArcSetProvider solver, Digraph<?> g) {
            try {
                if (solver.getClass() != SimpleFeedbackArcSetProvider.class || g.getClass() != MapDigraph.class
                        || executor.get(solver) != null || vertices.get(g) != vertexFactory
                        || edges.get(g) != edgeFactory) return null;
                Object map = table.get(g);
                return map != null && map.getClass() == LinkedHashMap.class ? (Map<?, ?>) map : null;
            } catch (IllegalAccessException unavailable) {
                return null;
            }
        }
    }

    // A custom equals, hashCode or comparison could have side effects, even when keys are identical.
    private static final ClassValue<Boolean> IDENTITY = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> type) {
            try {
                return !Comparable.class.isAssignableFrom(type)
                        && type.getMethod("hashCode").getDeclaringClass() == Object.class
                        && type.getMethod("equals", Object.class).getDeclaringClass() == Object.class;
            } catch (ReflectiveOperationException | LinkageError | SecurityException unsupported) {
                return false;
            }
        }
    };

    private record Snapshot<V>(FeedbackArcSetProvider solver, Object[] keys, int[] values, FeedbackArcSet<V> result) {
        // Store each vertex with its degree, followed by that row's targets and weights in iteration order.
        boolean scan(Map<?, ?> table, boolean capture) {
            int i = 0;
            for (var entry : table.entrySet()) {
                var row = entry.getValue();
                if (row == Object2IntMaps.emptyMap()) {
                    if (!slot(i++, entry.getKey(), 0, capture)) return false;
                    continue;
                }
                if (row == null || row.getClass() != Object2IntLinkedOpenHashMap.class) return false;
                var edges = (Object2IntLinkedOpenHashMap<?>) row;
                if (!slot(i++, entry.getKey(), edges.size(), capture)) return false;
                var it = edges.object2IntEntrySet().fastIterator();
                while (it.hasNext()) {
                    var e = it.next();
                    if (!slot(i++, e.getKey(), e.getIntValue(), capture)) return false;
                }
            }
            return i == keys.length;
        }

        boolean slot(int i, Object key, int value, boolean capture) {
            if (i >= keys.length) return false;
            if (!capture) return keys[i] == key && values[i] == value;
            if (key == null || !IDENTITY.get(key.getClass())) return false;
            keys[i] = key;
            values[i] = value;
            return true;
        }
    }

    @SuppressWarnings("unchecked")
    public static <V> FeedbackArcSet<V> solve(FeedbackArcSetProvider solver, Digraph<V> graph, int edges) {
        Access a = access;
        var table = a == null ? null : a.read(solver, graph);
        if (table == null || table.size() > 32 || edges > 48 || edges < 3)
            return solver.getFeedbackArcSet(graph, graph, FeedbackArcSetPolicy.MIN_WEIGHT);

        int size = table.size() + edges;
        var ref = LAST.get();
        var prior = ref == null ? null : ref.get();
        if (prior != null && prior.solver == solver && prior.keys.length == size && prior.scan(table, false))
            return (FeedbackArcSet<V>) prior.result;

        var input = new Snapshot<V>(solver, new Object[size], new int[size], null);
        boolean usable = input.scan(table, true);
        var result = solver.getFeedbackArcSet(graph, graph, FeedbackArcSetPolicy.MIN_WEIGHT);
        if (usable && result != null && result.getEdgeCount() != 0)
            LAST.set(new WeakReference<>(new Snapshot<>(solver, input.keys, input.values, result)));
        return result;
    }
}
