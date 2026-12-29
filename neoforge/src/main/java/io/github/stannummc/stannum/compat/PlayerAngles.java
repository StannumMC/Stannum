package io.github.stannummc.stannum.compat;

public final class PlayerAngles {
    private static final float PI = (float) Math.PI;
    private static final float TAU = 2 * PI;

    private PlayerAngles() {}

    public static boolean normal(float delta, float a, float b) {
        return delta >= 0 && delta <= 1 && Float.isFinite(a) && Float.isFinite(b);
    }

    private static float wrap(float angle) {
        float value = angle + PI;
        return (Math.abs(value) < TAU ? value : value % TAU) - PI;
    }

    public static float lerpAngle(float delta, float a, float b) {
        float start = wrap(a);
        return wrap(start + wrap(wrap(b) - start) * delta);
    }

    public static float interpolateRotation(float a, float b, float delta) {
        float start = wrap(a), end = wrap(b);
        float difference = end - start;
        if (difference > PI) end -= TAU;
        else if (difference < -PI) end += TAU;
        return wrap(start + (end - start) * delta);
    }
}
