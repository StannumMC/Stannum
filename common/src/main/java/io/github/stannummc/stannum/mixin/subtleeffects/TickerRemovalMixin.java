package io.github.stannummc.stannum.mixin.subtleeffects;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "einstein.subtle_effects.ticking.tickers.TickerManager", remap = false)
abstract class TickerRemovalMixin {}
