package io.github.stannummc.stannum.mixin.etf;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "traben.entity_texture_features.features.ETFManager", remap = false)
abstract class PlayerTextureLookupMixin {}
