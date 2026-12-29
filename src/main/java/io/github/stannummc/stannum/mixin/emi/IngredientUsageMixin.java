package io.github.stannummc.stannum.mixin.emi;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "dev.emi.emi.api.recipe.EmiPlayerInventory", remap = false)
abstract class IngredientUsageMixin {}
