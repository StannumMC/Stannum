package io.github.stannummc.stannum.mixin.sodium;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "net.caffeinemc.mods.sodium.client.world.biome.LevelBiomeSlice", remap = false)
abstract class LazyBiomeBiasMixin {}
