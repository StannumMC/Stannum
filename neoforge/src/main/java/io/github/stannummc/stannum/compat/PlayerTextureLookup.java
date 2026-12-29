package io.github.stannummc.stannum.compat;

import java.util.Map;

public final class PlayerTextureLookup {
    private static final Object ABSENT = new Object();

    private PlayerTextureLookup() {}

    public static Object read(Map<Object, Object> map, Object key, Class<?> exact) {
        if (map.getClass() == exact) return map.getOrDefault(key, ABSENT);
        return map.containsKey(key) ? map.get(key) : ABSENT;
    }

    public static boolean present(Object texture) {
        return texture != ABSENT;
    }
}
