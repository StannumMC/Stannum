package io.github.stannummc.stannum.mixin.superbwarfare;

import com.atsuishio.superbwarfare.data.gun.DefaultGunData;
import com.atsuishio.superbwarfare.data.gun.GunData;
import io.github.stannummc.stannum.compat.superbwarfare.SuperbWarfareCompat;
import kotlin.jvm.functions.Function0;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(value = GunData.Companion.class, remap = false)
public abstract class SuperbWarfareGunDataCompanionMixin {
    @Inject(
            method = "from(Lnet/minecraft/world/item/ItemStack;Lkotlin/jvm/functions/Function0;)Lcom/atsuishio/superbwarfare/data/gun/GunData;",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private void stannum$fastLookupCompanion(ItemStack stack, Function0<DefaultGunData> supplier,
                                             CallbackInfoReturnable<GunData> cir) {
        if (supplier == null) {
            GunData cached = SuperbWarfareCompat.lookupGunDataMru(stack);
            if (cached != null) {
                cir.setReturnValue(cached);
            }
        }
    }

    @Inject(
            method = "from(Lnet/minecraft/world/item/ItemStack;Lkotlin/jvm/functions/Function0;)Lcom/atsuishio/superbwarfare/data/gun/GunData;",
            at = @At("RETURN"),
            cancellable = true,
            remap = false
    )
    private void stannum$storeCompanionMru(ItemStack stack, Function0<DefaultGunData> supplier,
                                           CallbackInfoReturnable<GunData> cir) {
        if (supplier == null) {
            GunData current = cir.getReturnValue();
            GunData updated = SuperbWarfareCompat.storeGunDataMru(stack, current);
            if (updated != current) {
                cir.setReturnValue(updated);
            }
        }
    }
}
