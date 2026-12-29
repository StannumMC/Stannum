package io.github.stannummc.stannum.compat;

import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class BookExceptions {
    private BookExceptions() {}

    public static boolean canSkipLookup(List<?> exceptions, ResourceLocation id) {
        return id != null && id.getClass() == ResourceLocation.class && exceptions != null
                && (exceptions == Collections.emptyList() || exceptions == List.of()
                || (exceptions.getClass() == ArrayList.class && exceptions.isEmpty()));
    }
}
