package io.github.stannummc.stannum.compat.storage;

import java.util.HashSet;
import java.util.Set;

public final class CraftableSnapshot {
    private CraftableSnapshot() {}

    public static boolean unchanged(Set<?> current, Set<?> previous, Class<?> itemKey, boolean singletonOnly) {
        if (current == null || current.getClass() != HashSet.class || current.isEmpty() || previous == null
                || (singletonOnly && current.size() != 1)) return false;
        String name = previous.getClass().getName();
        if (!name.equals("com.google.common.collect.RegularImmutableSet")
                && !name.equals("com.google.common.collect.SingletonImmutableSet")) return false;
        if (current.size() != previous.size()) return false;
        var old = previous.iterator();
        for (Object key : current) {
            if (key == null || key.getClass() != itemKey || !old.hasNext() || key != old.next()) return false;
        }
        return !old.hasNext();
    }
}
