package io.github.stannummc.stannum.mixin.shouldersurfing;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "com.github.exopandora.shouldersurfing.client.ShoulderSurfingCamera", remap = false)
abstract class ZoomDistanceMixin {}
