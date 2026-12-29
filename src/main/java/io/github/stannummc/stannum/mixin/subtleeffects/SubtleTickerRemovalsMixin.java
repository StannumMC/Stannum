package io.github.stannummc.stannum.mixin.subtleeffects;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "einstein.subtle_effects.tickers.TickerManager", priority = 500, remap = false)
abstract class SubtleTickerRemovalsMixin {}
