package io.github.stannummc.stannum.compat;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/** Preserve the JDK 17 toMap collector's encounter order, bucket insertion and Integer overflow. */
public final class ClumpedExperience {
    private static final Class<?> SINGLETON = Collections.singletonMap(1, 1).getClass();

    private ClumpedExperience() {}

    @SuppressWarnings("unchecked")
    public static Map<Integer, Integer> merge(Object[] source) {
        if (source == null || source.getClass() != Map[].class || source.length != 2) return null;
        var maps = (Map<Integer, Integer>[]) source;
        if (!standard(maps[0]) || !standard(maps[1])) return null;
        Map<Integer, Integer> combined = new HashMap<>();
        for (var map : maps) {
            for (var entry : map.entrySet()) combined.merge(entry.getKey(), entry.getValue(), Integer::sum);
        }
        return combined;
    }

    private static boolean standard(Map<?, ?> map) {
        return map != null && (map.getClass() == HashMap.class || map.getClass() == SINGLETON);
    }
}
