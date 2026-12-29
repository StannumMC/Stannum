package io.github.stannummc.stannum.mixin.sereneseasons;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "sereneseasons.season.SeasonColorHandlers", remap = false)
abstract class EmptyColorOverridesMixin {}
