package io.github.stannummc.stannum.mixin.sodium;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "net.caffeinemc.mods.sodium.client.world.biome.LevelColorCache", remap = false)
abstract class BiomeSliceReadMixin {}
