package io.github.stannummc.stannum.compat;

import net.minecraft.world.phys.Vec3;

/** Last configuration only. Never stores a world, a sound origin, a hit, or a shared Vec3. */
public final class InitialSoundRays {
    private static volatile InitialSoundRays last;
    private final double[] values;

    private InitialSoundRays(int count) {
        values = new double[count * 3];
        for (int i = 0; i < count; i++) {
            float pitch = pitch((float) i / count);
            float yaw = 10.166408f * i;
            values[3 * i] = Math.cos(pitch) * Math.cos(yaw);
            values[3 * i + 1] = Math.cos(pitch) * Math.sin(yaw);
            values[3 * i + 2] = Math.sin(pitch);
        }
    }

    private static float pitch(float progress) {
        return (float) Math.asin(progress * 2.0f - 1.0f);
    }

    public static InitialSoundRays select(int count) {
        if (count < 8 || count > 64) return null;
        var rays = last;
        if (rays == null || rays.values.length != 3 * count) last = rays = new InitialSoundRays(count);
        return rays;
    }

    public static Vec3 direction(InitialSoundRays rays, int index, float progress, float yaw) {
        if (rays != null && index >= 0 && index < rays.values.length / 3) {
            int start = index * 3;
            return new Vec3(rays.values[start], rays.values[start + 1], rays.values[start + 2]);
        }
        float pitch = pitch(progress);
        return new Vec3(Math.cos(pitch) * Math.cos(yaw), Math.cos(pitch) * Math.sin(yaw), Math.sin(pitch));
    }
}
