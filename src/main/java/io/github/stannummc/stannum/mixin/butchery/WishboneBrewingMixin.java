package io.github.stannummc.stannum.mixin.butchery;

import io.github.stannummc.stannum.compat.ButcheryCompat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = {
        "net.mcreator.butcher.recipes.brewing.MagicWishboneRecipeBrewingRecipe",
        "net.mcreator.butchery.recipes.brewing.MagicWishboneRecipeBrewingRecipe"
}, remap = false)
abstract class WishboneBrewingMixin {
    @Inject(method = "isInput(Lnet/minecraft/world/item/ItemStack;)Z", at = @At("HEAD"), cancellable = true, require = 0)
    private void stannum$matchWishbone(ItemStack stack, CallbackInfoReturnable<Boolean> callback) {
        callback.setReturnValue(ButcheryCompat.isWishbone(stack));
    }

    @Inject(method = "isIngredient(Lnet/minecraft/world/item/ItemStack;)Z", at = @At("HEAD"), cancellable = true, require = 0)
    private void stannum$matchReagent(ItemStack stack, CallbackInfoReturnable<Boolean> callback) {
        callback.setReturnValue(stack != null && stack.m_150930_(Items.f_42686_));
    }
}
