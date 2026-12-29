package io.github.stannummc.stannum.compat;

import java.util.function.Function;

/** Owned by a single skeleton animator. No entity or model key survives in this pool. */
public final class RibTransforms implements Function<Object, Object> {
    public interface Owner {
        void stannum$activateRibs();
    }

    public interface Entry {
        void stannum$clearRibs();
    }

    // 26 ribs twice, plus the body. Any additional requests use the original factory.
    private final Entry[] entries = new Entry[53];
    private int cursor;
    private Function<Object, Object> factory;

    public static RibTransforms activate(RibTransforms pool) {
        if (pool == null) return new RibTransforms();
        if (pool.cursor < 0) pool.cursor = 0;
        return pool;
    }

    /** Only called after both transform maps have been cleared, never between attack phases. */
    public static void cleared(RibTransforms pool) {
        if (pool != null) pool.cursor = -1;
    }

    public static Function<Object, Object> choose(Function<Object, Object> factory, RibTransforms pool) {
        if (pool == null || pool.cursor < 0 || pool.cursor == pool.entries.length) return factory;
        pool.factory = factory; // The verified non-capturing constructor lambda.
        return pool;
    }

    @Override
    public Object apply(Object part) {
        int i = cursor++;
        Entry entry = entries[i];
        if (entry == null) {
            Object fresh = factory.apply(part);
            if (fresh instanceof Entry verified) entries[i] = verified;
            return fresh;
        }
        entry.stannum$clearRibs();
        return entry;
    }
}
