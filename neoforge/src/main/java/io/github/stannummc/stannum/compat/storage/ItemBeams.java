package io.github.stannummc.stannum.compat.storage;

import java.util.function.BiFunction;

/** Marker and scratch operations for the paired beam renderer. No state crosses an item draw. */
public interface ItemBeams {
    static Object type(Object texture, boolean translucent, Object[] cache, int slot,
                       BiFunction<Object, Boolean, ?> factory) {
        if (!translucent || texture == null || !factory.getClass().getName().equals("net.minecraft.Util$11")) {
            return factory.apply(texture, translucent);
        }
        if (cache[4] != factory) {
            cache[0] = cache[2] = null;
            cache[4] = factory;
        }
        if (cache[slot] == texture) return cache[slot + 1];
        Object result = factory.apply(texture, true);
        if (result != null) {
            cache[slot] = texture;
            cache[slot + 1] = result;
        }
        return result;
    }
}
