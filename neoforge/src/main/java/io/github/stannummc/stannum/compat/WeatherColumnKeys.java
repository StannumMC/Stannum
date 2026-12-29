package io.github.stannummc.stannum.compat;

import com.mojang.datafixers.util.Pair;

/** The render window is at most 21 x 21. Keep only immutable integer keys, never interval lists or worlds. */
public final class WeatherColumnKeys {
    private static final Pair<?, ?>[] KEYS = new Pair<?, ?>[32 * 32];

    private WeatherColumnKeys() {}

    public static Pair<?, ?> key(int x, int z) {
        int slot = ((x & 31) << 5) | (z & 31);
        Pair<?, ?> key = KEYS[slot];
        if (key == null || (Integer) key.getFirst() != x || (Integer) key.getSecond() != z) {
            key = Pair.of(x, z);
            KEYS[slot] = key;
        }
        return key;
    }
}
