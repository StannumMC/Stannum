package io.github.stannummc.stannum.resources;

import com.github.alexthe666.citadel.client.model.TabulaModel;

import java.util.concurrent.ConcurrentHashMap;

public final class DragonModelLookupCache {
    public static final boolean ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.fastDragonModelLookup", "true"));

    private static final ConcurrentHashMap<Object, ConcurrentHashMap<Object, TabulaModel>> CACHE =
            new ConcurrentHashMap<>(32);

    private DragonModelLookupCache() {}

    public static TabulaModel get(Object pose, Object modelType) {
        if (pose == null || modelType == null) {
            return null;
        }
        var byType = CACHE.get(pose);
        return byType != null ? byType.get(modelType) : null;
    }

    public static void put(Object pose, Object modelType, TabulaModel model) {
        if (pose == null || modelType == null || model == null) {
            return;
        }
        CACHE.computeIfAbsent(pose, ignored -> new ConcurrentHashMap<>(8)).put(modelType, model);
    }

    public static void clear() {
        CACHE.clear();
    }
}
