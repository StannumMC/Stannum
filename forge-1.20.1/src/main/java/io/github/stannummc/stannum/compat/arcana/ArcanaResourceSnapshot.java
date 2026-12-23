package io.github.stannummc.stannum.compat.arcana;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.function.ToLongFunction;

/** A temporary list for the three Arcana resource maps. Only the sort permutation survives a frame. */
public final class ArcanaResourceSnapshot extends ArrayList<Object> {
    private static final ThreadLocal<ArcanaResourceSnapshot> SPARE = new ThreadLocal<>();
    private static final int RETAIN_LIMIT = 8192;
    private Integer[] order = new Integer[0];
    private long[] keys = new long[0];
    private Object[] sorted = new Object[0];
    private int previousSize;
    private final Comparator<Integer> byKey = (a, b) -> {
        int value = Long.compare(keys[a], keys[b]);
        return value == 0 ? Integer.compare(a, b) : value;
    };

    public static ArcanaResourceSnapshot acquire() {
        var list = SPARE.get();
        if (list == null) return new ArcanaResourceSnapshot();
        SPARE.set(null);
        return list;
    }

    public void release() {
        if (size() <= RETAIN_LIMIT && order.length <= RETAIN_LIMIT) {
            clear();
            SPARE.set(this);
        }
    }

    @Override
    public boolean addAll(Collection<?> values) {
        int before = size();
        for (Object value : values) add(value);
        return size() != before;
    }

    /** Arcana reads one timestamp under the cache lock. Ties retain this frame's map iteration order. */
    public void sortKeys(ToLongFunction<Object> timestamp) {
        int count = size();
        if (count < 2) return;
        if (order.length < count) {
            order = new Integer[count];
            sorted = new Object[count];
            keys = new long[count];
            previousSize = 0;
        }
        if (previousSize != count) {
            for (int i = 0; i < count; i++) order[i] = i;
            previousSize = count;
        }
        for (int i = 0; i < count; i++) keys[i] = timestamp.applyAsLong(get(i));
        for (int i = 1; i < count; i++) {
            if (byKey.compare(order[i - 1], order[i]) > 0) {
                Arrays.sort(order, 0, count, byKey);
                break;
            }
        }
        for (int i = 0; i < count; i++) sorted[i] = get(order[i]);
        for (int i = 0; i < count; i++) {
            set(i, sorted[i]);
            sorted[i] = null;
        }
    }
}
