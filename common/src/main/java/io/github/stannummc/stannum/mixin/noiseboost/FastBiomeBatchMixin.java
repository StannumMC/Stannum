package io.github.stannummc.stannum.mixin.noiseboost;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = {
        "cn.star.noise_boost.noise.FastWorldgen",
        "cn.star.noise_boost.noise.FastBiomeGen"
}, priority = 1500, remap = false)
abstract class FastBiomeBatchMixin {}
