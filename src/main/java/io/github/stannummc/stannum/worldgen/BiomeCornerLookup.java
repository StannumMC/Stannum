package io.github.stannummc.stannum.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.LinearCongruentialGenerator;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;

import java.util.Arrays;

public final class BiomeCornerLookup {
    private static final int CACHE_SIZE = 32;
    private static final ThreadLocal<Entry[]> CACHE = ThreadLocal.withInitial(() -> new Entry[CACHE_SIZE]);

    private BiomeCornerLookup() {}

    public static Holder<Biome> getBiome(BiomeManager.NoiseBiomeSource source, long seed, BlockPos position) {
        int blockX = position.m_123341_() - 2;
        int blockY = position.m_123342_() - 2;
        int blockZ = position.m_123343_() - 2;
        int quartX = blockX >> 2;
        int quartY = blockY >> 2;
        int quartZ = blockZ >> 2;
        int slot = (quartX * 73856093 ^ quartY * 19349663 ^ quartZ * 83492791) & (CACHE_SIZE - 1);
        Entry[] cache = CACHE.get();
        Entry entry = cache[slot];
        if (entry == null) {
            entry = new Entry();
            cache[slot] = entry;
            entry.reset(seed, quartX, quartY, quartZ);
        } else if (entry.seed != seed
                || entry.x != quartX || entry.y != quartY || entry.z != quartZ) {
            entry.reset(seed, quartX, quartY, quartZ);
        }

        int localX = blockX & 3;
        int localY = blockY & 3;
        int localZ = blockZ & 3;
        int corner = entry.closest(localX, localY, localZ);
        // Chunk biome palettes can change while the source object stays the same.
        return source.m_203495_(quartX + (corner >> 2), quartY + ((corner >> 1) & 1), quartZ + (corner & 1));
    }

    private static final class Entry {
        private long seed;
        private int x;
        private int y;
        private int z;
        private final double[] offsetX = new double[8];
        private final double[] offsetY = new double[8];
        private final double[] offsetZ = new double[8];
        private final byte[] winners = new byte[64];

        private void reset(long newSeed, int quartX, int quartY, int quartZ) {
            seed = newSeed;
            x = quartX;
            y = quartY;
            z = quartZ;
            Arrays.fill(winners, (byte) -1);
            for (int dx = 0; dx < 2; dx++) {
                long xSeed = LinearCongruentialGenerator.m_13972_(seed, x + dx);
                for (int dy = 0; dy < 2; dy++) {
                    long xySeed = LinearCongruentialGenerator.m_13972_(xSeed, y + dy);
                    for (int dz = 0; dz < 2; dz++) {
                        int corner = dx * 4 + dy * 2 + dz;
                        long value = LinearCongruentialGenerator.m_13972_(xySeed, z + dz);
                        value = LinearCongruentialGenerator.m_13972_(value, x + dx);
                        value = LinearCongruentialGenerator.m_13972_(value, y + dy);
                        value = LinearCongruentialGenerator.m_13972_(value, z + dz);
                        offsetX[corner] = offset(value);
                        value = LinearCongruentialGenerator.m_13972_(value, seed);
                        offsetY[corner] = offset(value);
                        value = LinearCongruentialGenerator.m_13972_(value, seed);
                        offsetZ[corner] = offset(value);
                    }
                }
            }
        }

        private int closest(int localX, int localY, int localZ) {
            int index = localX * 16 + localY * 4 + localZ;
            int winner = winners[index];
            if (winner >= 0) {
                return winner;
            }
            double fractionX = localX / 4.0;
            double fractionY = localY / 4.0;
            double fractionZ = localZ / 4.0;
            double best = Double.POSITIVE_INFINITY;
            for (int corner = 0; corner < 8; corner++) {
                double dx = fractionX - (corner >> 2) + offsetX[corner];
                double dy = fractionY - ((corner >> 1) & 1) + offsetY[corner];
                double dz = fractionZ - (corner & 1) + offsetZ[corner];
                // Preserve vanilla's addition order and first-corner tie breaking.
                double distance = dz * dz + dy * dy + dx * dx;
                if (distance < best) {
                    best = distance;
                    winner = corner;
                }
            }
            winners[index] = (byte) winner;
            return winner;
        }

        private static double offset(long value) {
            return (((value >> 24) & 1023) / 1024.0 - 0.5) * 0.9;
        }
    }

}
