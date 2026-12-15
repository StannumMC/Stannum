package io.github.stannummc.stannum.mixin.slashblade;

import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.trading.MerchantOffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "cn.mmf.slashblade_addon.VillagerSlashBladeListing", remap = false)
abstract class SlashBladeTradePreviewMixin {
    @Inject(method = "m_213663_(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/util/RandomSource;)"
            + "Lnet/minecraft/world/item/trading/MerchantOffer;", at = @At("HEAD"), cancellable = true)
    private void stannum$skipWorldlessTradePreview(Entity entity, RandomSource random,
                                                   CallbackInfoReturnable<MerchantOffer> callback) {
        // JER accepts an absent offer when a listing cannot be constructed without a villager.
        if (entity == null) {
            callback.setReturnValue(null);
        }
    }
}
