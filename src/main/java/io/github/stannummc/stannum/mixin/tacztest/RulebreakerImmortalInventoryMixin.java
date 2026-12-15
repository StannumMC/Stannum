package io.github.stannummc.stannum.mixin.tacztest;

import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Pseudo
@Mixin(targets = "com.yongye.tacztest.event.ImmortalHandler", remap = false)
abstract class RulebreakerImmortalInventoryMixin {
    @Shadow
    private static boolean isImmortalStack(ItemStack stack) {
        throw new AssertionError();
    }

    @Unique
    private static boolean stannum$containsImmortalItem(Iterable<ItemStack> slots) {
        if (slots != null && slots.getClass() == NonNullList.class) {
            var list = (NonNullList<ItemStack>) slots;
            for (int slot = 0; slot < list.size(); slot++) {
                if (isImmortalStack(list.get(slot))) return true;
            }
        } else {
            for (ItemStack stack : slots) {
                if (isImmortalStack(stack)) return true;
            }
        }
        return false;
    }
}
