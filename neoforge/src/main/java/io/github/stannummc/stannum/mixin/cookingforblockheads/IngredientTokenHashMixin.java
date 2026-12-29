package io.github.stannummc.stannum.mixin.cookingforblockheads;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "net.blay09.mods.cookingforblockheads.crafting.CraftingOperation$IngredientTokenKey", remap = false)
abstract class IngredientTokenHashMixin {}
