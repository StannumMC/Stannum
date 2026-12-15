package com.teamtea.eclipticseasons.client.util;

public final class ColorHelper {
    public static int getRed(int color) {
        return (color >> 16) & 255;
    }

    public static int getGreen(int color) {
        return (color >> 8) & 255;
    }

    public static int getBlue(int color) {
        return color & 255;
    }

    public static int getAlpha(int color) {
        return (color >> 24) & 255;
    }

    public static int simplyMixColor(int color1, float alpha1, int color2, float alpha2) {
        int r = (int) (getRed(color1) * alpha1 + getRed(color2) * alpha2);
        int g = (int) (getGreen(color1) * alpha1 + getGreen(color2) * alpha2);
        int b = (int) (getBlue(color1) * alpha1 + getBlue(color2) * alpha2);
        int a = (int) (getAlpha(color1) * alpha1 + getAlpha(color2) * alpha2);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
}
