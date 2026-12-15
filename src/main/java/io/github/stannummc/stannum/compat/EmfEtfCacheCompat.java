package io.github.stannummc.stannum.compat;

import io.github.stannummc.stannum.compat.oculus.OculusShadowState;

import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntityType;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Zero-leak, lock-free allocation caches for EMF, ETF, and Iris/Oculus entity render-type wrapping:
 * <ul>
 *   <li>{@link #cachedBlockEntityTypeString(Object)}: eliminates per-call {@code Object.toString()}
 *       allocations in EMF's {@code BlockEntity.emf$getTypeString()} ({@code -Dstannum.emfTypeCache=false}).</li>
 *   <li>{@link #cachedBlockEntityTranslationKey(BlockEntityType)}: caches immutable
 *       {@code "block.<ns>.<path>"} keys in {@code ETFApi.getBlockEntityTypeToTranslationKey}
 *       ({@code -Dstannum.etfAllocFix=false}).</li>
 *   <li>{@link #cachedRes(String)} &amp; {@link #cachedRes(String, String)}: bounded 2-way lock-free
 *       cache of immutable {@link ResourceLocation} instances for {@code ETFUtils2.res}
 *       ({@code -Dstannum.etfAllocFix=false}).</li>
 *   <li>{@link #wrapOuterCached(String, RenderType, RenderStateShard)}: bounded 2-way lock-free
 *       cache for Iris/Mekalus {@code OuterWrappedRenderType.wrapExactlyOnce}
 *       ({@code -Dstannum.etfAllocFix=false}).</li>
 * </ul>
 */
public final class EmfEtfCacheCompat {
    public static final String EMF_TYPE_CACHE_PROPERTY = "stannum.emfTypeCache";
    public static final String ETF_ALLOC_FIX_PROPERTY = "stannum.etfAllocFix";

    private static final boolean EMF_TYPE_CACHE_ENABLED =
            Boolean.parseBoolean(System.getProperty(EMF_TYPE_CACHE_PROPERTY, "true"));
    private static final boolean ETF_ALLOC_FIX_ENABLED =
            Boolean.parseBoolean(System.getProperty(ETF_ALLOC_FIX_PROPERTY, "true"));

    private static final int TYPE_CACHE_MAX_ENTRIES = 4096;
    private static final String NULL_SENTINEL = new String();

    private static final ConcurrentHashMap<Object, String> BE_TYPE_STRING_CACHE =
            new ConcurrentHashMap<>(128);
    private static final ConcurrentHashMap<BlockEntityType<?>, String> BE_TRANSLATION_KEY_CACHE =
            new ConcurrentHashMap<>(128);

    // Bounded, lock-free 2-way set-associative caches (power-of-two sets, zero GC leak, safe publication).
    private static final int RES_SETS_MASK = 1023; // 1024 sets * 2 ways = 2048 slots
    private static final Res1Entry[] RES1_TABLE = new Res1Entry[(RES_SETS_MASK + 1) << 1];
    private static final Res2Entry[] RES2_TABLE = new Res2Entry[(RES_SETS_MASK + 1) << 1];

    private record Res1Entry(String fullPath, ResourceLocation value) {}

    private record Res2Entry(String namespace, String path, ResourceLocation value) {}

    /**
     * Reusable mutable state holder eliminating per-entity {@code EMFAnimationEntityContext$IterationContext}
     * record allocations inside EMF's {@code LivingEntityRenderer} feature-layer guard.
     *
     * <p>Typed with {@link Object} for EMF-owned references so this class never triggers classloading of
     * optional EMF classes when EMF is absent.
     */
    public static final class SavedIteration {
        public long entityRenderCount;
        public Object entity;
        public Object layerFactory;
        public Boolean lodFrameSkipping;
        public float shadowSize;
        public float shadowOpacity;
        public float leashX;
        public float leashY;
        public float leashZ;
        public float shadowX;
        public float shadowZ;
    }

    private EmfEtfCacheCompat() {}

    public static boolean isEmfTypeCacheEnabled() {
        return EMF_TYPE_CACHE_ENABLED;
    }

    public static boolean isEtfAllocFixEnabled() {
        return ETF_ALLOC_FIX_ENABLED;
    }

    /**
     * Drop-in replacement for {@code BlockEntityType.toString()} inside EMF's
     * {@code BlockEntity.emf$getTypeString()}. Preserves exact NPE semantics when {@code type == null}.
     */
    public static String cachedBlockEntityTypeString(Object type) {
        if (type == null || !EMF_TYPE_CACHE_ENABLED) {
            return type.toString();
        }
        String cached = BE_TYPE_STRING_CACHE.get(type);
        if (cached != null) {
            return cached;
        }
        String computed = type.toString();
        if (computed != null && BE_TYPE_STRING_CACHE.size() < TYPE_CACHE_MAX_ENTRIES) {
            String raced = BE_TYPE_STRING_CACHE.putIfAbsent(type, computed);
            if (raced != null) {
                return raced;
            }
        }
        return computed;
    }

    /**
     * Drop-in cached replacement for {@code ETFApi.getBlockEntityTypeToTranslationKey(BlockEntityType)}.
     */
    public static String cachedBlockEntityTranslationKey(BlockEntityType<?> type) {
        if (type == null) {
            return null;
        }
        if (!ETF_ALLOC_FIX_ENABLED) {
            ResourceLocation id = BlockEntityType.m_58954_(type);
            return id == null ? null : "block." + id.m_135827_() + "." + id.m_135815_();
        }
        String cached = BE_TRANSLATION_KEY_CACHE.get(type);
        if (cached != null) {
            return cached == NULL_SENTINEL ? null : cached;
        }
        ResourceLocation id = BlockEntityType.m_58954_(type);
        String computed = id == null ? NULL_SENTINEL : ("block." + id.m_135827_() + "." + id.m_135815_());
        if (BE_TRANSLATION_KEY_CACHE.size() < TYPE_CACHE_MAX_ENTRIES) {
            String raced = BE_TRANSLATION_KEY_CACHE.putIfAbsent(type, computed);
            if (raced != null) {
                return raced == NULL_SENTINEL ? null : raced;
            }
        }
        return computed == NULL_SENTINEL ? null : computed;
    }

    /**
     * Bounded lock-free cached replacement for {@code ETFUtils2.res(String)}.
     * Invalid strings still construct directly and throw {@code ResourceLocationException} without caching.
     */
    public static ResourceLocation cachedRes(String fullPath) {
        if (!ETF_ALLOC_FIX_ENABLED || fullPath == null) {
            return new ResourceLocation(fullPath);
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
        ResourceLocation created = new ResourceLocation(fullPath);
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
        if (!ETF_ALLOC_FIX_ENABLED || namespace == null || path == null) {
            return new ResourceLocation(namespace, path);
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
        ResourceLocation created = new ResourceLocation(namespace, path);
        Res2Entry entry = new Res2Entry(namespace, path, created);
        if (e0 == null) {
            RES2_TABLE[base] = entry;
        } else {
            RES2_TABLE[base + 1] = e0;
            RES2_TABLE[base] = entry;
        }
        return created;
    }

    /**
     * Bounded lock-free cached replacement for Iris/Mekalus
     * {@code OuterWrappedRenderType.wrapExactlyOnce(String, RenderType, RenderStateShard)}.
     *
     * <p>Isolated behind {@link OuterWrapBridge} so Oculus/Iris classes are never loaded when absent.
     */
    public static Object wrapOuterCached(String name, RenderType wrapped, RenderStateShard extra) {
        return OuterWrapBridge.wrap(name, wrapped, extra);
    }

    public static void clearCachesForTesting() {
        BE_TYPE_STRING_CACHE.clear();
        BE_TRANSLATION_KEY_CACHE.clear();
        java.util.Arrays.fill(RES1_TABLE, null);
        java.util.Arrays.fill(RES2_TABLE, null);
        if (OculusShadowState.isAvailable()) {
            try {
                OuterWrapBridge.clear();
            } catch (Throwable ignored) {
            }
        }
    }

    private static int mixHash(int h) {
        h ^= (h >>> 16);
        h *= 0x85ebca6b;
        h ^= (h >>> 13);
        return h;
    }

    /**
     * Separate nested class isolating Iris {@code OuterWrappedRenderType} from {@link EmfEtfCacheCompat}.
     */
    private static final class OuterWrapBridge {
        private static final int SETS_MASK = 255; // 256 sets * 2 ways = 512 immutable slots
        private static final WrapEntry[] TABLE = new WrapEntry[(SETS_MASK + 1) << 1];

        private record WrapEntry(
                String name,
                RenderType wrapped,
                RenderStateShard extra,
                net.irisshaders.iris.layer.OuterWrappedRenderType result) {}

        static net.irisshaders.iris.layer.OuterWrappedRenderType wrap(
                String name, RenderType wrapped, RenderStateShard extra) {
            if (wrapped instanceof net.irisshaders.iris.layer.OuterWrappedRenderType existing) {
                wrapped = existing.unwrap();
            }
            if (!ETF_ALLOC_FIX_ENABLED || name == null || wrapped == null || extra == null) {
                return new net.irisshaders.iris.layer.OuterWrappedRenderType(name, wrapped, extra);
            }
            int hash = mixHash(System.identityHashCode(wrapped)
                    ^ (System.identityHashCode(extra) * 31)
                    ^ name.hashCode());
            int base = (hash & SETS_MASK) << 1;
            WrapEntry e0 = TABLE[base];
            if (e0 != null && e0.wrapped == wrapped && e0.extra == extra
                    && (e0.name == name || e0.name.equals(name))) {
                return e0.result;
            }
            WrapEntry e1 = TABLE[base + 1];
            if (e1 != null && e1.wrapped == wrapped && e1.extra == extra
                    && (e1.name == name || e1.name.equals(name))) {
                return e1.result;
            }
            net.irisshaders.iris.layer.OuterWrappedRenderType created =
                    new net.irisshaders.iris.layer.OuterWrappedRenderType(name, wrapped, extra);
            WrapEntry entry = new WrapEntry(name, wrapped, extra, created);
            if (e0 == null) {
                TABLE[base] = entry;
            } else {
                TABLE[base + 1] = e0;
                TABLE[base] = entry;
            }
            return created;
        }

        static void clear() {
            java.util.Arrays.fill(TABLE, null);
        }
    }
}
