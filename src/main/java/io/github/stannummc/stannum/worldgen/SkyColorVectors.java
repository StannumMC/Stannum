package io.github.stannummc.stannum.worldgen;

import net.minecraft.world.phys.Vec3;

/** Keeps the immutable RGB vectors used by a sky-color sampler. */
public final class SkyColorVectors {
    private static final int CAPACITY = 32;
    private static final ThreadLocal<SkyColorVectors> LOCAL = ThreadLocal.withInitial(SkyColorVectors::new);

    private final int[] colors = new int[CAPACITY];
    private final Vec3[] vectors = new Vec3[CAPACITY];

    private SkyColorVectors() {}

    public static Vec3 fromRgb(int rgb) {
        SkyColorVectors cache = LOCAL.get();
        int color = rgb & 0xFFFFFF;
        int slot = (color ^ (color >>> 8) ^ (color >>> 16)) & (CAPACITY - 1);
        Vec3 vector = cache.vectors[slot];
        if (vector == null || cache.colors[slot] != color) {
            vector = Vec3.m_82501_(color);
            cache.colors[slot] = color;
            cache.vectors[slot] = vector;
        }
        return vector;
    }
}
