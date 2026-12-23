package io.github.stannummc.stannum.compat;


import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntityType;

import java.util.concurrent.ConcurrentHashMap;

public final class EmfEtfCacheCompat {
    private EmfEtfCacheCompat() {}

    private static final int TYPE_CACHE_MAX_ENTRIES = 4096;
    private static final ConcurrentHashMap<BlockEntityType<?>, String> BE_TRANSLATION_KEY_CACHE =
            new ConcurrentHashMap<>(128);

    // Bounded, lock-free 2-way set-associative caches (power-of-two sets, zero GC leak, safe publication).
    private static final int RES_SETS_MASK = 1023; // 1024 sets * 2 ways = 2048 slots
    private static final Res1Entry[] RES1_TABLE = new Res1Entry[(RES_SETS_MASK + 1) << 1];
    private static final Res2Entry[] RES2_TABLE = new Res2Entry[(RES_SETS_MASK + 1) << 1];

    private record Res1Entry(String fullPath, ResourceLocation value) {}

    private record Res2Entry(String namespace, String path, ResourceLocation value) {}

    public static String cachedBlockEntityTranslationKey(BlockEntityType<?> type) {
        if (type == null) {
            return null;
        }
        String cached = BE_TRANSLATION_KEY_CACHE.get(type);
        if (cached != null) {
            return cached;
        }
        ResourceLocation id = BlockEntityType.getKey(type);
        if (id == null) return null;
        String computed = ("block." + id.getNamespace() + "." + id.getPath());
        if (BE_TRANSLATION_KEY_CACHE.size() < TYPE_CACHE_MAX_ENTRIES) {
            String raced = BE_TRANSLATION_KEY_CACHE.putIfAbsent(type, computed);
            if (raced != null) {
                return raced;
            }
        }
        return computed;
    }

    /**
     * Bounded lock-free cached replacement for {@code ETFUtils2.res(String)}.
     * Invalid strings still construct directly and throw {@code ResourceLocationException} without caching.
     */
    public static ResourceLocation cachedRes(String fullPath) {
        if (fullPath == null) {
            return ResourceLocation.parse(fullPath);
        }
        int base = (mixHash(fullPath.hashCode()) & RES_SETS_MASK) << 1;
        Res1Entry e0 = RES1_TABLE[base];
        if (e0 != null && fullPath.equals(e0.fullPath)) {
            return e0.value;
        }
        Res1Entry e1 = RES1_TABLE[base + 1];
        if (e1 != null && fullPath.equals(e1.fullPath)) {
            return e1.value;
        }
        ResourceLocation created = ResourceLocation.parse(fullPath);
        Res1Entry entry = new Res1Entry(fullPath, created);
        if (e0 == null) {
            RES1_TABLE[base] = entry;
        } else {
            // Shift MRU to slot 0 and evict slot 1.
            RES1_TABLE[base + 1] = e0;
            RES1_TABLE[base] = entry;
        }
        return created;
    }

    /**
     * Bounded lock-free cached replacement for {@code ETFUtils2.res(String, String)}.
     */
    public static ResourceLocation cachedRes(String namespace, String path) {
        if (namespace == null || path == null) {
            return ResourceLocation.fromNamespaceAndPath(namespace, path);
        }
        int hash = mixHash(namespace.hashCode() * 31 + path.hashCode());
        int base = (hash & RES_SETS_MASK) << 1;
        Res2Entry e0 = RES2_TABLE[base];
        if (e0 != null && namespace.equals(e0.namespace) && path.equals(e0.path)) {
            return e0.value;
        }
        Res2Entry e1 = RES2_TABLE[base + 1];
        if (e1 != null && namespace.equals(e1.namespace) && path.equals(e1.path)) {
            return e1.value;
        }
        ResourceLocation created = ResourceLocation.fromNamespaceAndPath(namespace, path);
        Res2Entry entry = new Res2Entry(namespace, path, created);
        if (e0 == null) {
            RES2_TABLE[base] = entry;
        } else {
            RES2_TABLE[base + 1] = e0;
            RES2_TABLE[base] = entry;
        }
        return created;
    }

    private static int mixHash(int h) {
        h ^= (h >>> 16);
        h *= 0x85ebca6b;
        h ^= (h >>> 13);
        return h;
    }
}
