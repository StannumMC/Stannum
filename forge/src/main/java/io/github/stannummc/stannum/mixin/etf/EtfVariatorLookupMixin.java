package io.github.stannummc.stannum.mixin.etf;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "traben.entity_texture_features.features.ETFManager", priority = 500, remap = false)
abstract class EtfVariatorLookupMixin {}
