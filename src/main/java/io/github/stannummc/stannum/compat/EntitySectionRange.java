package io.github.stannummc.stannum.compat;

import it.unimi.dsi.fastutil.longs.LongBidirectionalIterator;
import it.unimi.dsi.fastutil.longs.LongSortedSet;

public final class EntitySectionRange {
    private EntitySectionRange() {}

    public static LongBidirectionalIterator iterator(LongSortedSet sections, long from, long to) {
        if (from >= to) return sections.subSet(from, to).iterator();
        // The tree iterator starts strictly after its key. The subset included from.
        return from == Long.MIN_VALUE ? sections.iterator() : sections.iterator(from - 1);
    }
}
