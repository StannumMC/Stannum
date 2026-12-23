package io.github.stannummc.stannum.compat.tacz;

import net.minecraft.resources.ResourceLocation;

import java.util.concurrent.ConcurrentHashMap;

/** Parsed identifiers are independent of the current gun, world, and resource pack. */
public final class TacZResourceIdCache {
    static final boolean ENABLED = Boolean.parseBoolean(System.getProperty("stannum.taczIdCache", "true"));
    private static final int MAX_SIZE = 2048;
    private static final Object INVALID = new Object();
    private static final ConcurrentHashMap<String, Object> IDS = new ConcurrentHashMap<>(256);

    private TacZResourceIdCache() {}

    public static ResourceLocation parse(String raw, ResourceLocation fallback) {
        if (raw == null) {
            return fallback;
        }
        if (!ENABLED) {
            ResourceLocation parsed = ResourceLocation.m_135820_(raw);
            return parsed != null ? parsed : fallback;
        }
        Object cached = IDS.get(raw);
        if (cached != null) {
            return cached == INVALID ? fallback : (ResourceLocation) cached;
        }
        ResourceLocation parsed = ResourceLocation.m_135820_(raw);
        if (IDS.size() >= MAX_SIZE) {
            IDS.clear();
        }
        IDS.put(raw, parsed != null ? parsed : INVALID);
        return parsed != null ? parsed : fallback;
    }
}
