package com.atsuishio.superbwarfare.data.gun;
import com.atsuishio.superbwarfare.data.gun.value.IntValue;
import com.google.common.cache.LoadingCache;
import kotlin.jvm.functions.Function0;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
public final class GunData {
    public static final Companion Companion = new Companion();
    public static LoadingCache<ItemStack, GunData> DATA_CACHE;
    public ItemStack stack;
    public CompoundTag tag;
    public IntValue ammo;
    public <T> T get(GunProp<?, T> prop) { return null; }
    public static GunData from(ItemStack stack) { return null; }
    public static GunData from(ItemStack stack, Function0<DefaultGunData> supplier) { return null; }
    public static final class Companion {
        public GunData from(ItemStack stack) { return null; }
        public GunData from(ItemStack stack, Function0<DefaultGunData> supplier) { return null; }
    }
}
