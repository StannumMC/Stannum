package io.github.stannummc.stannum.mixin.goetydargui;

import com.luoyanyuchen.goetydargui.ritual.RSHelper;
import io.github.stannummc.stannum.compat.goety.addons.GoetyDarGuiCompat;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Replaces repeated {@code ResourceLocation} parsing + {@code 7x} inventory/Curios scans per
 * ingredient in {@link RSHelper} with pre-resolved {@code Item} set single-pass lookup.
 */
@Mixin(value = RSHelper.class, remap = false)
public abstract class GoetyDarGuiRsGridLookupMixin {

    @Inject(
            method = "findCreativeWirelessGrid(Lnet/minecraft/world/entity/player/Player;)Lnet/minecraft/world/item/ItemStack;",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void stannum$fastFindWirelessGrid(Player player, CallbackInfoReturnable<ItemStack> cir) {
        cir.setReturnValue(GoetyDarGuiCompat.findWirelessGridFast(player));
    }
}
