package io.github.stannummc.stannum.mixin.eclipticseasons;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.teamtea.eclipticseasons.common.core.crop.CropGrowthHandler", priority = 900, remap = false)
abstract class RandomTickCropGuardMixin {}
