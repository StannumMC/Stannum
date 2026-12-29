package io.github.stannummc.stannum.compat;

public interface EntityIconSource {
    boolean stannum$hasIconEntity();

    static boolean onlyMinimap(Object icon, float partialTick, Class<?> nativeIcon) {
        return partialTick >= 0.0f && partialTick < 1.0f && icon instanceof EntityIconSource source
                && icon.getClass() == nativeIcon && source.stannum$hasIconEntity();
    }
}
