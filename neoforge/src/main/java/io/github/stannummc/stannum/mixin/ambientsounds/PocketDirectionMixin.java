package io.github.stannummc.stannum.mixin.ambientsounds;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "team.creative.ambientsounds.environment.pocket.AirPocketScanner", remap = false)
abstract class PocketDirectionMixin {}
