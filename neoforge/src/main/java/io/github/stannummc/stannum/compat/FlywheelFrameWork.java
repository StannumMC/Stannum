package io.github.stannummc.stannum.compat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class FlywheelFrameWork {
    private FlywheelFrameWork() {}

    public static <T> List<T> snapshot(Map<?, T> map) {
        var values = map.values();
        if (map.getClass() == ConcurrentHashMap.class) {
            int size = values.size();
            if (size >= 32 && size <= 1_048_576) {
                var result = new ArrayList<T>(size);
                values.forEach(result::add);
                return result;
            }
        }
        return new ArrayList<>(values);
    }

    public static long[] set(long[] words, int bit) {
        if (words == null) words = new long[92]; // 18 x 18 x 18
        words[bit >>> 6] |= 1L << bit;
        return words;
    }

    public static int used(long[] words) {
        int count = words == null ? 0 : words.length;
        while (count > 0 && words[count - 1] == 0) count--;
        return count;
    }
}
