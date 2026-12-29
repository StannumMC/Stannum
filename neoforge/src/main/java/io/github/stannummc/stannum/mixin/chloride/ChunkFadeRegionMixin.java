package io.github.stannummc.stannum.mixin.chloride;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "me.srrapero720.chloride.impl.ChunkFade$Region", remap = false)
abstract class ChunkFadeRegionMixin {}
