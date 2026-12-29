package io.github.stannummc.stannum.mixin.sodiumlights;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "net.minecraft.world.entity.Entity", priority = 800, remap = false)
abstract class LightTrackerMixin {}
