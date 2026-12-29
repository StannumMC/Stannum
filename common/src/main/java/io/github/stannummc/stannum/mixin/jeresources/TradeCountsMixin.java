package io.github.stannummc.stannum.mixin.jeresources;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "jeresources.collection.TradeList", remap = false)
abstract class TradeCountsMixin {}
