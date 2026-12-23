package io.github.stannummc.stannum.compat;

import net.minecraftforge.fml.ModList;

public final class RefinedStorageCompatibility {
    public static final boolean DISK_MODEL_1_X = ModList.get().getModContainerById("refinedstorage")
            .map(mod -> !mod.getModInfo().getVersion().toString().startsWith("2."))
            .orElse(false);

    private RefinedStorageCompatibility() {}
}
