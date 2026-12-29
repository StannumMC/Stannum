package io.github.stannummc.stannum.compat;

import net.minecraftforge.common.util.LazyOptional;

/** Implemented only on a verified Forge LazyOptional. The original supplier and validity checks still run. */
public interface ResolvedCapability {
    Object stannum$resolveOrNull();

    static Object read(LazyOptional<?> value) {
        if (value instanceof ResolvedCapability direct && value.getClass() == LazyOptional.class) {
            return direct.stannum$resolveOrNull();
        }
        return value.resolve().orElse(null);
    }
}
