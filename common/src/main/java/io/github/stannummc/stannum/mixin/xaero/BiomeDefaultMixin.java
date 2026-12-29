package io.github.stannummc.stannum.mixin.xaero;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "xaero.map.file.worldsave.biome.WorldDataBiomeManager", remap = false)
abstract class BiomeDefaultMixin {}
