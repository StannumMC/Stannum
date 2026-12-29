package io.github.stannummc.stannum.mixin.embeddium;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "org.embeddedt.embeddium.impl.world.WorldSlice", remap = false)
abstract class EmptySectionFillMixin {}
