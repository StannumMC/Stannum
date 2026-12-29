package io.github.stannummc.stannum.compat;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;

import java.util.AbstractMap;
import java.util.Map;
import java.util.Set;

/** One private table per Citadel job. Cancelled jobs need no backing arrays. */
public final class VisitedNodes<V> extends AbstractMap<Integer, V> {
    private Int2ObjectOpenHashMap<V> table;

    private Int2ObjectOpenHashMap<V> writable() {
        if (table == null) table = new Int2ObjectOpenHashMap<>(4);
        return table;
    }

    public static <V> V get(Map<Integer, V> map, int key) {
        if (map instanceof VisitedNodes<V> nodes) {
            return nodes.table == null ? null : nodes.table.get(key);
        }
        return map.get(key);
    }

    public static <V> V put(Map<Integer, V> map, int key, V value) {
        return map instanceof VisitedNodes<V> nodes ? nodes.writable().put(key, value) : map.put(key, value);
    }

    @Override
    public V put(Integer key, V value) {
        return writable().put(key.intValue(), value);
    }

    @Override
    public Set<Entry<Integer, V>> entrySet() {
        return writable().entrySet();
    }
}
