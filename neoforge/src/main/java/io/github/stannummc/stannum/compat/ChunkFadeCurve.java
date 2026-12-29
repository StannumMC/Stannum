package io.github.stannummc.stannum.compat;

public final class ChunkFadeCurve {
    private static final float[] FAST = curve(500);
    private static final float[] SLOW = curve(1500);

    private ChunkFadeCurve() {}

    private static float[] curve(int millis) {
        float[] values = new float[millis + 1];
        for (int i = 0; i <= millis; i++) values[i] = fade(i, millis);
        return values;
    }

    private static float fade(long age, int duration) {
        float t = Math.min(1.0F, (float) age / (float) duration);
        return t * t * (3.0F - 2.0F * t);
    }

    public static boolean fill(float[] target, long[] born, int duration, long now) {
        if (duration != 500 && duration != 1500) return false;
        if (target == null || born == null || target.length != 256 || born.length != 256) return false;
        float[] values = duration == 500 ? FAST : SLOW;
        for (int i = 0; i < 256; i++) {
            long age = now - born[i];
            target[i] = age < 0 ? fade(age, duration) : values[(int) Math.min(age, (long) duration)];
        }
        return true;
    }
}
