package io.github.stannummc.stannum.mixin.twilightforest;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "twilightforest.util.Restriction", remap = false)
abstract class RestrictionLookupMixin {}
