package io.github.stannummc.stannum.compat;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Resolves the Wishbone item across both legacy Butchery 2.x (modId "butcher")
 * and modern Butchery 4.x/5.x+ (modId "butchery").
 */
public final class ButcheryCompat {
    private static final ResourceLocation MODERN_WISHBONE = new ResourceLocation("butchery", "wishbone");
    private static final ResourceLocation LEGACY_WISHBONE = new ResourceLocation("butcher", "wishbone");
    private static volatile Item cachedWishbone;

    private ButcheryCompat() {}

    public static boolean isWishbone(ItemStack stack) {
        if (stack == null || stack.m_41619_()) {
            return false;
        }
        Item wishbone = cachedWishbone;
        if (wishbone == null) {
            wishbone = resolveWishbone();
            if (wishbone == null) {
                return false;
            }
            cachedWishbone = wishbone;
        }
        return stack.m_150930_(wishbone);
    }

    private static Item resolveWishbone() {
        Item modern = ForgeRegistries.ITEMS.getValue(MODERN_WISHBONE);
        if (modern != null && modern != Items.f_41852_) {
            return modern;
        }
        Item legacy = ForgeRegistries.ITEMS.getValue(LEGACY_WISHBONE);
        if (legacy != null && legacy != Items.f_41852_) {
            return legacy;
        }
        return null;
    }
}
