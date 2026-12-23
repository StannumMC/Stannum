package io.github.stannummc.stannum.mixin.superbwarfare;

import com.atsuishio.superbwarfare.data.gun.GunData;
import io.github.stannummc.stannum.compat.superbwarfare.GunWrapperCache;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(value = GunData.class, remap = false)
public abstract class SuperbWarfareGunDataMixin {
    @Inject(
            method = "from(Lnet/minecraft/world/item/ItemStack;)Lcom/atsuishio/superbwarfare/data/gun/GunData;",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private static void stannum$fastLookup(ItemStack stack, CallbackInfoReturnable<GunData> cir) {
        GunData cached = GunWrapperCache.lookupGunDataMru(stack);
        if (cached != null) {
            cir.setReturnValue(cached);
        }
    }

    @Inject(
            method = "from(Lnet/minecraft/world/item/ItemStack;)Lcom/atsuishio/superbwarfare/data/gun/GunData;",
            at = @At("RETURN"),
            remap = false
    )
    private static void stannum$storeMru(ItemStack stack, CallbackInfoReturnable<GunData> cir) {
        GunWrapperCache.storeGunDataMru(stack, cir.getReturnValue());
    }
}
