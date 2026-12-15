package io.github.stannummc.stannum.worldgen;

import it.unimi.dsi.fastutil.HashCommon;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.world.level.chunk.DataLayer;

/** Copy-on-write tables for the primitive operations of the vanilla light stores. */
public final class SectionLightMaps {
    private static final int SHARDS = Long.SIZE;

    private SectionLightMaps() {}

    private static int shard(long section) {
        // Keep mutations for nearby columns together and distribute their hash tables independently.
        long regionX = section >> 44;
        long regionZ = (section << 22) >> 44;
        return (int) (HashCommon.mix(regionX * 0x9E3779B97F4A7C15L ^ regionZ) >>> 58);
    }

    public static final class Layers extends Long2ObjectOpenHashMap<DataLayer> {
        private Long2ObjectOpenHashMap<DataLayer>[] shards;
        private long shared;

        @SuppressWarnings("unchecked")
        public Layers() {
            super(0);
            shards = (Long2ObjectOpenHashMap<DataLayer>[]) new Long2ObjectOpenHashMap<?>[SHARDS];
        }

        @Override
        public DataLayer get(long key) {
            return getOrDefault(key, defaultReturnValue());
        }

        @Override
        public DataLayer getOrDefault(long key, DataLayer fallback) {
            var data = shards[shard(key)];
            return data == null ? fallback : data.getOrDefault(key, fallback);
        }

        @Override
        public boolean containsKey(long key) {
            var data = shards[shard(key)];
            return data != null && data.containsKey(key);
        }

        @Override
        public DataLayer put(long key, DataLayer value) {
            int slot = shard(key);
            var data = writable(slot);
            int before = data.size();
            DataLayer previous = data.put(key, value);
            if (data.size() == before) return previous;
            size++;
            return defaultReturnValue();
        }

        @Override
        public DataLayer remove(long key) {
            int slot = shard(key);
            var data = shards[slot];
            if (data == null || !data.containsKey(key)) return defaultReturnValue();
            DataLayer removed = writable(slot).remove(key);
            size--;
            return removed;
        }

        @Override
        public Layers clone() {
            Layers copy = (Layers) super.clone();
            copy.shards = shards.clone();
            copy.shared = shared = -1L;
            return copy;
        }

        private Long2ObjectOpenHashMap<DataLayer> writable(int slot) {
            long bit = 1L << slot;
            var data = shards[slot];
            if (data == null) {
                shards[slot] = data = new Long2ObjectOpenHashMap<>();
            } else if ((shared & bit) != 0) {
                shards[slot] = data = data.clone();
            }
            shared &= ~bit;
            return data;
        }
    }

    public static final class Heights extends Long2IntOpenHashMap {
        private Long2IntOpenHashMap[] shards = new Long2IntOpenHashMap[SHARDS];
        private long shared;

        public Heights() {
            super(0);
        }

        @Override
        public int get(long key) {
            return getOrDefault(key, defaultReturnValue());
        }

        @Override
        public int getOrDefault(long key, int fallback) {
            var heights = shards[shard(key)];
            return heights == null ? fallback : heights.getOrDefault(key, fallback);
        }

        @Override
        public boolean containsKey(long key) {
            var heights = shards[shard(key)];
            return heights != null && heights.containsKey(key);
        }

        @Override
        public int put(long key, int value) {
            int slot = shard(key);
            var heights = writable(slot);
            int before = heights.size();
            int previous = heights.put(key, value);
            if (heights.size() == before) return previous;
            size++;
            return defaultReturnValue();
        }

        @Override
        public int remove(long key) {
            int slot = shard(key);
            var heights = shards[slot];
            if (heights == null || !heights.containsKey(key)) return defaultReturnValue();
            int removed = writable(slot).remove(key);
            size--;
            return removed;
        }

        @Override
        public Heights clone() {
            Heights copy = (Heights) super.clone();
            copy.shards = shards.clone();
            copy.shared = shared = -1L;
            return copy;
        }

        private Long2IntOpenHashMap writable(int slot) {
            long bit = 1L << slot;
            var heights = shards[slot];
            if (heights == null) {
                shards[slot] = heights = new Long2IntOpenHashMap();
            } else if ((shared & bit) != 0) {
                shards[slot] = heights = heights.clone();
            }
            shared &= ~bit;
            return heights;
        }
    }
}
