package io.github.stannummc.stannum.compat;

import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;

public final class LightSectionIndex {
    private LightSectionIndex() {}

    public static boolean empty(Long2IntMap indices) {
        return indices != null && indices.getClass() == Long2IntOpenHashMap.class && indices.isEmpty();
    }
}
