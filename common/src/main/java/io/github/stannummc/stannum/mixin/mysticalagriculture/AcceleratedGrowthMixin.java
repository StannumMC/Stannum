package io.github.stannummc.stannum.mixin.mysticalagriculture;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.blakebr0.mysticalagriculture.block.GrowthAcceleratorBlock", remap = false)
abstract class AcceleratedGrowthMixin {}
