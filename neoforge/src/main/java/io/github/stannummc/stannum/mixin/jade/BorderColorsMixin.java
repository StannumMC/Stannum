package io.github.stannummc.stannum.mixin.jade;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "snownee.jade.api.ui.BoxStyle$GradientBorder", remap = false)
abstract class BorderColorsMixin {}
