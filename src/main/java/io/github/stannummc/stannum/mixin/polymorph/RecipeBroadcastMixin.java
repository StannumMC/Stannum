package io.github.stannummc.stannum.mixin.polymorph;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.illusivesoulworks.polymorph.common.capability.AbstractRecipeData", remap = false)
abstract class RecipeBroadcastMixin {}
