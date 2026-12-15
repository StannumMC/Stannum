package com.atsuishio.superbwarfare.resource.gun;
import com.google.common.cache.LoadingCache;
import net.minecraft.world.item.ItemStack;
public class GunResource {
    public static LoadingCache<ItemStack, GunResource> RESOURCE_CACHE;
    public ItemStack stack;
    public static GunResource from(ItemStack stack) { return null; }
    public DefaultGunResource compute() { return null; }
    public static DefaultGunResource compute(ItemStack stack) { return null; }
}
