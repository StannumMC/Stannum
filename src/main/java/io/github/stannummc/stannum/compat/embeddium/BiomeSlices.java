package io.github.stannummc.stannum.compat.embeddium;

import it.unimi.dsi.fastutil.objects.Reference2ReferenceOpenHashMap;

public final class BiomeSlices {
    private BiomeSlices() {}

    public static Object lookup(Reference2ReferenceOpenHashMap<?, ?> slices, Object resolver) {
        return slices != null && slices.getClass() == Reference2ReferenceOpenHashMap.class
                && slices.defaultReturnValue() == null ? slices.get(resolver) : null;
    }
}
