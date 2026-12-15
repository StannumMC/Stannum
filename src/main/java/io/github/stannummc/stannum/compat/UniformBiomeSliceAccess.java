package io.github.stannummc.stannum.compat;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;

/**
 * Exposes a single uniform {@link Biome} holder when all 1,728 quart cells in an Embeddium
 * {@code BiomeSlice} reference the exact same holder instance.
 */
public interface UniformBiomeSliceAccess {
    Holder<Biome> stannum$getUniformBiome();
}
