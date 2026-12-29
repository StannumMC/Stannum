package io.github.stannummc.stannum.mixin.lambdynlights;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "dev.lambdaurora.lambdynlights.engine.DynamicLightingEngine", remap = false)
abstract class EmptyLightCellsMixin {}
