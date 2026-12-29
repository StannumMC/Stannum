package io.github.stannummc.stannum.compat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Function;

public final class SegmentLists {
    private SegmentLists() {}

    public static <K,V> Function<K, List<V>> factory(Function<K, List<V>> original, LinkedHashMap<?, ?> affinities) {
        if (affinities != null && affinities.getClass() == LinkedHashMap.class) {
            int used = affinities.size();
            if (used > 0 && used < 32) return key -> new ArrayList<>(2);
        }
        return original;
    }
}
