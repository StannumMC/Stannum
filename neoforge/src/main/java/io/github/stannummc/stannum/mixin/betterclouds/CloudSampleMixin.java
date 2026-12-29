package io.github.stannummc.stannum.mixin.betterclouds;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "com.qendolin.betterclouds.clouds.ChunkedGenerator$Task", remap = false)
abstract class CloudSampleMixin {}
