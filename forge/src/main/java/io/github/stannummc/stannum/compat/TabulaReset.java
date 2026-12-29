package io.github.stannummc.stannum.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;

import java.util.Map;

public interface TabulaReset {
    interface Box {}

    void stannum$resetParts(Iterable<?> parts);

    static boolean reset(Object model, Map<?, ?> cubes, Class<?> box) {
        if (!(model instanceof TabulaReset reset) || cubes == null || cubes.getClass() != Object2ObjectOpenHashMap.class
                || cubes.size() < 32 || !Box.class.isAssignableFrom(box) || !RenderSystem.isOnRenderThread()) return false;
        var values = cubes.values();
        for (var value : values) {
            if (value == null || value.getClass() != box) return false;
        }
        reset.stannum$resetParts(values);
        return true;
    }
}
