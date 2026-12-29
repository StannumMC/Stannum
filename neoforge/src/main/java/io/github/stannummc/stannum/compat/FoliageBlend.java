package io.github.stannummc.stannum.compat;

import com.google.common.collect.HashMultimap;
import com.google.common.collect.Multimap;
import java.util.Collections;
import java.util.Iterator;

public final class FoliageBlend {
    private static final int MASK = 0x00ff00ff;

    private FoliageBlend() {}

    public static <K, V> Iterator<V> overrides(Multimap<K, V> map, K type) {
        if (map.getClass() == HashMultimap.class && map.isEmpty()) return Collections.emptyIterator();
        return map.get(type).iterator();
    }

    public static int mix2d(int a, int b, int c, int d, float x, float y) {
        if (a == b && b == c && c == d) return a;
        int horizontal = weight(x);
        return mix(mix(a, c, horizontal), mix(b, d, horizontal), weight(y));
    }

    private static int weight(float x) {
        return x <= 0 ? 0 : x >= 1 ? 255 : Math.round(x * 255f);
    }

    private static int mix(int a, int b, int w) {
        int inverse = 255 - w;
        int rb = divide((a & MASK) * inverse + (b & MASK) * w);
        int ga = divide(((a >>> 8) & MASK) * inverse + ((b >>> 8) & MASK) * w);
        return rb | ga << 8;
    }

    // Round two independent unsigned 16-bit lanes by 255. A lane never exceeds 65025 + 128 + 254.
    private static int divide(int pair) {
        int adjusted = pair + 0x00800080;
        return ((adjusted + ((adjusted >>> 8) & MASK)) >>> 8) & MASK;
    }
}
