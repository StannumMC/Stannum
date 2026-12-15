package io.github.stannummc.stannum.mixin.superbwarfare;

import com.atsuishio.superbwarfare.resource.gun.GunResource;
import io.github.stannummc.stannum.compat.superbwarfare.SuperbWarfareCompat;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(value = GunResource.class, remap = false)
public abstract class SuperbWarfareGunResourceMixin {
    @Inject(
            method = "from(Lnet/minecraft/world/item/ItemStack;)Lcom/atsuishio/superbwarfare/resource/gun/GunResource;",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private static void stannum$fastLookup(ItemStack stack, CallbackInfoReturnable<GunResource> cir) {
        GunResource cached = SuperbWarfareCompat.lookupGunResourceMru(stack);
        if (cached != null) {
            cir.setReturnValue(cached);
        }
    }

    @Inject(
            method = "from(Lnet/minecraft/world/item/ItemStack;)Lcom/atsuishio/superbwarfare/resource/gun/GunResource;",
            at = @At("RETURN"),
            remap = false
    )
    private static void stannum$storeMru(ItemStack stack, CallbackInfoReturnable<GunResource> cir) {
        SuperbWarfareCompat.storeGunResourceMru(stack, cir.getReturnValue());
    }
}
