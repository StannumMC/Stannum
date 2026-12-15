package io.github.stannummc.stannum.mixin.ironsspellbooks;

import io.github.stannummc.stannum.compat.IronsSpellbooksModernCompat;
import io.redspace.ironsspellbooks.jei.AlchemistCauldronJeiRecipe;
import io.redspace.ironsspellbooks.jei.AlchemistCauldronRecipeMaker;
import mezz.jei.api.recipe.vanilla.IVanillaRecipeFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.stream.Stream;

@Pseudo
@Mixin(value = AlchemistCauldronRecipeMaker.class, remap = false)
abstract class CauldronRecipeLookupModernMixin {
    @Inject(method = "getPotionRecipes(Lmezz/jei/api/recipe/vanilla/IVanillaRecipeFactory;"
            + "Lio/redspace/ironsspellbooks/jei/JeiPlugin$ItemFinder;)Ljava/util/stream/Stream;",
            at = @At("HEAD"), cancellable = true, require = 0)
    private static void stannum$indexModernPotionRecipes(
            IVanillaRecipeFactory factory,
            @Coerce Object itemFinder,
            CallbackInfoReturnable<Stream<AlchemistCauldronJeiRecipe>> callback) {
        Stream<AlchemistCauldronJeiRecipe> optimized =
                IronsSpellbooksModernCompat.getPotionRecipes(AlchemistCauldronRecipeMaker.class);
        if (optimized != null) {
            callback.setReturnValue(optimized);
        }
    }
}
