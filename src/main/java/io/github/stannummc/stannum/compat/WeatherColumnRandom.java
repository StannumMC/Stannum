package io.github.stannummc.stannum.compat;

import net.minecraft.util.RandomSource;

public final class WeatherColumnRandom {
    private WeatherColumnRandom() {}

    /** Each render invocation owns its cache, and reseeding also resets the snow Gaussian state. */
    public static RandomSource forColumn(long seed, RandomSource cached) {
        if (cached == null) return RandomSource.m_216335_(seed);
        cached.m_188584_(seed);
        return cached;
    }
}
