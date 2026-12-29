package io.github.stannummc.stannum.compat;

import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongIterators;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

public final class TrackedLightChunks {
    private TrackedLightChunks() {}

    public static LongIterator previous(LongOpenHashSet chunks) {
        return chunks == null ? LongIterators.EMPTY_ITERATOR : chunks.iterator();
    }
}
