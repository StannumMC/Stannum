package io.github.stannummc.stannum.compat.storage;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;

public final class TimerEntries {
    private TimerEntries() {}

    public static <T> ObjectIterator<Int2ObjectMap.Entry<T>> iterate(Int2ObjectMap<T> timers) {
        if (timers.getClass() == Int2ObjectOpenHashMap.class && timers.size() >= 2) {
            return Int2ObjectMaps.fastIterator(timers);
        }
        return timers.int2ObjectEntrySet().iterator();
    }
}
