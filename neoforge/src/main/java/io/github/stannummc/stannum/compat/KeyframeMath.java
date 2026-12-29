package io.github.stannummc.stannum.compat;

public final class KeyframeMath {
    private KeyframeMath() {}

    public static boolean flat(Enum<?> ease, float progress, Float argument, float a, float b) {
        return argument == null && a == b && Float.isFinite(a) && Float.floatToRawIntBits(a) != Integer.MIN_VALUE
                && Float.floatToRawIntBits(b) != Integer.MIN_VALUE && progress >= 0f && progress <= 1f
                && ease != null && "INOUTSINE".equals(ease.name());
    }

    public static double remainder(double dividend, double divisor) {
        return Math.abs(dividend) < divisor ? dividend : dividend % divisor;
    }
}
