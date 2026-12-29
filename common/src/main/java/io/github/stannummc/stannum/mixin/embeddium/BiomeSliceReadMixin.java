package io.github.stannummc.stannum.mixin.embeddium;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "me.jellysquid.mods.sodium.client.world.biome.BiomeColorCache", remap = false)
abstract class BiomeSliceReadMixin {}
