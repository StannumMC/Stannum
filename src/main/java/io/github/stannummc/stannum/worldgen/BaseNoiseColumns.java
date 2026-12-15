package io.github.stannummc.stannum.worldgen;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

/** Read-only base columns shared by the two loops of one structure search. */
public final class BaseNoiseColumns {
    private final Long2ObjectOpenHashMap<NoiseColumn> columns = new Long2ObjectOpenHashMap<>(64);

    private BaseNoiseColumns() {}

    public static BaseNoiseColumns create(ChunkGenerator generator) {
        return generator != null && generator.getClass() == NoiseBasedChunkGenerator.class
                ? new BaseNoiseColumns() : null;
    }

    public static NoiseColumn get(ChunkGenerator generator, int x, int z,
                                  LevelHeightAccessor height, RandomState random, BaseNoiseColumns cache) {
        if (cache == null) return generator.m_214184_(x, z, height, random);
        long key = ((long) x << 32) | Integer.toUnsignedLong(z);
        NoiseColumn column = cache.columns.get(key);
        if (column == null) {
            column = generator.m_214184_(x, z, height, random);
            if (column != null) cache.columns.put(key, column);
        }
        return column;
    }
}
