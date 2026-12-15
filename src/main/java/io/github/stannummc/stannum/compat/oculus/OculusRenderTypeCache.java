package io.github.stannummc.stannum.compat.oculus;

import io.github.stannummc.stannum.compat.OptimizationWarnings;

import it.unimi.dsi.fastutil.objects.Object2ObjectMap;
import net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings;
import net.minecraft.core.Holder;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.client.ChunkRenderTypeSet;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ConcurrentModificationException;
import java.util.Map;

/**
 * Lock-free identity-keyed lookup snapshots for Oculus/Mekalus block render-type overrides
 * ({@code WorldRenderingSettings.blockTypeIds}) and Forge {@code ItemBlockRenderTypes.BLOCK_RENDER_TYPES}.
 *
 * <p>Eliminates per-block {@code ForgeRegistries.BLOCKS.getDelegateOrThrow(block)} hash lookups,
 * {@code Optional} / lambda allocations, and {@code Holder.Reference} map hashing during chunk meshing
 * across any shaderpack configuration (no shader, empty overrides, or arbitrary custom block properties).
 */
public final class OculusRenderTypeCache {
    public static final String PROPERTY = "stannum.oculusFastRenderTypes";
    public static final String VANILLA_LAYERS_PROPERTY = "stannum.oculusFastVanillaBlockLayers";

    private static final boolean FAST_RENDER_TYPES =
            Boolean.parseBoolean(System.getProperty(PROPERTY, "true"));
    private static final boolean FAST_VANILLA_LAYERS =
            Boolean.parseBoolean(System.getProperty(VANILLA_LAYERS_PROPERTY, "true"));

    private static final Snapshot INITIAL_EMPTY =
            new Snapshot(null, -1, true, true, null, null, 0, null);

    private static final Object OVERRIDE_LOCK = new Object();
    private static final Object VANILLA_LOCK = new Object();

    private static volatile Snapshot overrideSnapshot = INITIAL_EMPTY;
    private static volatile Snapshot vanillaSnapshot = INITIAL_EMPTY;
    private static volatile boolean overrideCacheBroken;
    private static volatile boolean vanillaCacheBroken;

    private OculusRenderTypeCache() {}

    public static ChunkRenderTypeSet lookupOverride(Block block) {
        Map<Holder.Reference<Block>, ChunkRenderTypeSet> map;
        try {
            map = WorldRenderingSettings.INSTANCE.getBlockTypeIds();
        } catch (Throwable failure) {
            if (!overrideCacheBroken) {
                overrideCacheBroken = true;
                OptimizationWarnings.fallback("oculus:RenderTypeOverrideCache",
                        "net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings", failure);
            }
            return null;
        }
        if (map == null) {
            return null;
        }
        return lookupOverrideInMap(block, map);
    }

    /** Package-visible and test-friendly entry point accepting an explicit override map. */
    public static ChunkRenderTypeSet lookupOverrideInMap(
            Block block, Map<Holder.Reference<Block>, ChunkRenderTypeSet> map) {
        if (map == null) {
            return null;
        }
        if (!FAST_RENDER_TYPES || overrideCacheBroken || block == null) {
            return fallbackLookup(map, block);
        }
        try {
            int size = map.size();
            Snapshot snap = overrideSnapshot;
            if (snap.sourceMap != map || snap.size != size) {
                snap = rebuildOverride(map);
                if (snap == null) {
                    return fallbackLookup(map, block);
                }
            }
            if (!snap.complete) {
                return fallbackLookup(map, block);
            }
            if (snap.empty) {
                return snap.defaultValue;
            }
            ChunkRenderTypeSet found = snap.get(block);
            return found != null ? found : snap.defaultValue;
        } catch (Throwable failure) {
            overrideCacheBroken = true;
            OptimizationWarnings.fallback("oculus:RenderTypeOverrideCache",
                    "WorldRenderingSettings.blockTypeIds", failure);
            return fallbackLookup(map, block);
        }
    }

    public static ChunkRenderTypeSet lookupBlockRenderTypes(
            Block block, Map<Holder.Reference<Block>, ChunkRenderTypeSet> blockRenderTypes) {
        if (blockRenderTypes == null) {
            return null;
        }
        if (!FAST_RENDER_TYPES || !FAST_VANILLA_LAYERS || vanillaCacheBroken || block == null) {
            return fallbackLookup(blockRenderTypes, block);
        }
        try {
            int size = blockRenderTypes.size();
            Snapshot snap = vanillaSnapshot;
            if (snap.sourceMap != blockRenderTypes || snap.size != size) {
                snap = rebuildVanilla(blockRenderTypes);
                if (snap == null) {
                    return fallbackLookup(blockRenderTypes, block);
                }
            }
            if (!snap.complete) {
                return fallbackLookup(blockRenderTypes, block);
            }
            if (snap.empty) {
                return snap.defaultValue;
            }
            ChunkRenderTypeSet found = snap.get(block);
            return found != null ? found : snap.defaultValue;
        } catch (Throwable failure) {
            vanillaCacheBroken = true;
            OptimizationWarnings.fallback("oculus:VanillaBlockRenderTypeCache",
                    "ItemBlockRenderTypes.BLOCK_RENDER_TYPES", failure);
            return fallbackLookup(blockRenderTypes, block);
        }
    }

    public static void invalidateOverrides(Map<Holder.Reference<Block>, ChunkRenderTypeSet> map) {
        try {
            synchronized (OVERRIDE_LOCK) {
                if (map == null) {
                    overrideSnapshot = INITIAL_EMPTY;
                } else {
                    Snapshot built = buildSnapshot(map, true);
                    overrideSnapshot = built != null ? built : INITIAL_EMPTY;
                }
            }
        } catch (Throwable failure) {
            overrideCacheBroken = true;
            overrideSnapshot = INITIAL_EMPTY;
            OptimizationWarnings.fallback("oculus:RenderTypeOverrideCache",
                    "WorldRenderingSettings.setBlockTypeIds", failure);
        }
    }

    public static void invalidateVanillaBlockTypes() {
        try {
            synchronized (VANILLA_LOCK) {
                vanillaSnapshot = INITIAL_EMPTY;
            }
        } catch (Throwable failure) {
            vanillaCacheBroken = true;
            vanillaSnapshot = INITIAL_EMPTY;
            OptimizationWarnings.fallback("oculus:VanillaBlockRenderTypeCache",
                    "ItemBlockRenderTypes.setRenderLayer", failure);
        }
    }

    private static Snapshot rebuildOverride(Map<Holder.Reference<Block>, ChunkRenderTypeSet> map) {
        synchronized (OVERRIDE_LOCK) {
            int size = map.size();
            Snapshot cur = overrideSnapshot;
            if (cur.sourceMap == map && cur.size == size) {
                return cur;
            }
            Snapshot built = buildSnapshot(map, true);
            if (built != null) {
                overrideSnapshot = built;
            }
            return built;
        }
    }

    private static Snapshot rebuildVanilla(Map<Holder.Reference<Block>, ChunkRenderTypeSet> map) {
        synchronized (VANILLA_LOCK) {
            int size = map.size();
            Snapshot cur = vanillaSnapshot;
            if (cur.sourceMap == map && cur.size == size) {
                return cur;
            }
            Snapshot built = buildSnapshot(map, false);
            if (built != null) {
                vanillaSnapshot = built;
            }
            return built;
        }
    }

    private static Snapshot buildSnapshot(
            Map<Holder.Reference<Block>, ChunkRenderTypeSet> map, boolean isOverride) {
        try {
            ChunkRenderTypeSet defaultValue = null;
            if (map instanceof Object2ObjectMap<?, ?> fastMap) {
                Object def = fastMap.defaultReturnValue();
                if (def instanceof ChunkRenderTypeSet set) {
                    defaultValue = set;
                } else if (def != null) {
                    return new Snapshot(map, map.size(), false, false, null, null, 0, null);
                }
            }
            int size = map.size();
            if (size == 0) {
                return new Snapshot(map, 0, true, true, null, null, 0, defaultValue);
            }
            int capacity = tableCapacity(size);
            int mask = capacity - 1;
            Block[] keys = new Block[capacity];
            ChunkRenderTypeSet[] values = new ChunkRenderTypeSet[capacity];
            int count = 0;
            for (Map.Entry<Holder.Reference<Block>, ChunkRenderTypeSet> entry : map.entrySet()) {
                Holder.Reference<Block> ref = entry.getKey();
                ChunkRenderTypeSet value = entry.getValue();
                if (ref == null || !ref.m_203633_()) {
                    return new Snapshot(map, size, false, false, null, null, 0, defaultValue);
                }
                Block block = ref.m_203334_();
                if (block == null) {
                    return new Snapshot(map, size, false, false, null, null, 0, defaultValue);
                }
                if (value == null) {
                    if (defaultValue != null) {
                        // Explicit null value overrides non-null defaultReturnValue: fall back to map.get().
                        return new Snapshot(map, size, false, false, null, null, 0, defaultValue);
                    }
                    continue;
                }
                int slot = mix(System.identityHashCode(block)) & mask;
                while (true) {
                    Block existing = keys[slot];
                    if (existing == null) {
                        keys[slot] = block;
                        values[slot] = value;
                        count++;
                        break;
                    }
                    if (existing == block) {
                        // Ambiguous duplicate holders mapping to the same Block: fall back cleanly.
                        return new Snapshot(map, size, false, false, null, null, 0, defaultValue);
                    }
                    slot = (slot + 1) & mask;
                }
            }
            if (count == 0) {
                return new Snapshot(map, size, true, true, null, null, 0, defaultValue);
            }
            return new Snapshot(map, size, false, true, keys, values, mask, defaultValue);
        } catch (ConcurrentModificationException ignored) {
            return null;
        } catch (Throwable failure) {
            if (isOverride) {
                overrideCacheBroken = true;
                OptimizationWarnings.fallback("oculus:RenderTypeOverrideCache",
                        "WorldRenderingSettings.blockTypeIds", failure);
            } else {
                vanillaCacheBroken = true;
                OptimizationWarnings.fallback("oculus:VanillaBlockRenderTypeCache",
                        "ItemBlockRenderTypes.BLOCK_RENDER_TYPES", failure);
            }
            return null;
        }
    }

    private static ChunkRenderTypeSet fallbackLookup(
            Map<Holder.Reference<Block>, ChunkRenderTypeSet> map, Block block) {
        return map.get(ForgeRegistries.BLOCKS.getDelegateOrThrow(block));
    }

    private static int tableCapacity(int entries) {
        int needed = Math.max(8, entries * 2);
        int cap = Integer.highestOneBit(needed - 1) << 1;
        return cap > 0 ? cap : (1 << 30);
    }

    private static int mix(int h) {
        h *= 0x9E3779B9;
        return h ^ (h >>> 16);
    }

    private static final class Snapshot {
        final Map<Holder.Reference<Block>, ChunkRenderTypeSet> sourceMap;
        final int size;
        final boolean empty;
        final boolean complete;
        final Block[] keys;
        final ChunkRenderTypeSet[] values;
        final int mask;
        final ChunkRenderTypeSet defaultValue;

        Snapshot(Map<Holder.Reference<Block>, ChunkRenderTypeSet> sourceMap,
                 int size,
                 boolean empty,
                 boolean complete,
                 Block[] keys,
                 ChunkRenderTypeSet[] values,
                 int mask,
                 ChunkRenderTypeSet defaultValue) {
            this.sourceMap = sourceMap;
            this.size = size;
            this.empty = empty;
            this.complete = complete;
            this.keys = keys;
            this.values = values;
            this.mask = mask;
            this.defaultValue = defaultValue;
        }

        ChunkRenderTypeSet get(Block block) {
            Block[] k = this.keys;
            int m = this.mask;
            int slot = mix(System.identityHashCode(block)) & m;
            while (true) {
                Block cur = k[slot];
                if (cur == block) {
                    return this.values[slot];
                }
                if (cur == null) {
                    return null;
                }
                slot = (slot + 1) & m;
            }
        }
    }
}
