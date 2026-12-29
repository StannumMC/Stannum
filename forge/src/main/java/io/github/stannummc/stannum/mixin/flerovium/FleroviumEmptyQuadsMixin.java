package io.github.stannummc.stannum.mixin.flerovium;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.moepus.flerovium.functions.FastSimpleBakedModelRenderer", priority = 500, remap = false)
abstract class FleroviumEmptyQuadsMixin {}
