package io.github.stannummc.stannum.mixin.solcarrot;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.cazsius.solcarrot.SOLCarrotConfig", remap = false)
abstract class FoodGlobMixin {}
