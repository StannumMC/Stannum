package io.github.stannummc.stannum.compat.storage;

import net.minecraft.world.item.Item;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandlerModifiable;

public final class BeeUpgrades {
    private BeeUpgrades() {}

    public static int count(LazyOptional<?> optional, Item requested) {
        Object resolved = optional.orElse(null);
        // Resolution can invalidate this optional. Check validity before the original cast.
        if (!optional.isPresent() || resolved == null) return 0;
        var inventory = (IItemHandlerModifiable) resolved;
        int matches = 0;
        for (int i = 0; i < inventory.getSlots(); i++) {
            if (inventory.getStackInSlot(i).m_41720_().equals(requested)) matches++;
        }
        return matches;
    }
}
