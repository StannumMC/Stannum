package io.github.stannummc.stannum.compat;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReferenceArray;

public final class RulebreakerEntityLookup {
    private static final int CACHE_SIZE = 512;
    private static final AtomicReferenceArray<Integer> ENTITY_IDS = new AtomicReferenceArray<>(CACHE_SIZE);
    private static final Class<?> IMMUTABLE_SET = Set.of().getClass();

    private RulebreakerEntityLookup() {}

    public static Object get(Map<?, ?> values, int id) {
        Integer key = values.getClass() == ConcurrentHashMap.class ? cachedKey(id) : Integer.valueOf(id);
        return values.get(key);
    }

    public static boolean contains(Set<?> ids, int id) {
        Class<?> type = ids.getClass();
        if (type == HashSet.class || type == LinkedHashSet.class || type == IMMUTABLE_SET) {
            return !ids.isEmpty() && ids.contains(cachedKey(id));
        }
        return ids.contains(Integer.valueOf(id));
    }

    private static Integer cachedKey(int id) {
        if (id >= -128 && id <= 127) return Integer.valueOf(id);
        int slot = (id ^ (id >>> 9)) & (CACHE_SIZE - 1);
        Integer key = ENTITY_IDS.get(slot);
        if (key == null || key.intValue() != id) {
            key = Integer.valueOf(id);
            ENTITY_IDS.set(slot, key);
        }
        return key;
    }
}
