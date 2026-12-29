package io.github.stannummc.stannum.mixin.farmersdelight;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "vectorwing.farmersdelight.common.crafting.CookingPotRecipe", remap = false)
abstract class PotIngredientsMixin {}
