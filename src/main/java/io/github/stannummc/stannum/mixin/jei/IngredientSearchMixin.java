package io.github.stannummc.stannum.mixin.jei;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "mezz.jei.gui.overlay.ingredients.IngredientGrid", remap = false)
abstract class IngredientSearchMixin {}
