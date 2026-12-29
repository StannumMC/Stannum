package io.github.stannummc.stannum.mixin.jade;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "snownee.jade.impl.Tooltip$Line", remap = false)
abstract class EmptyAlignmentMixin {}
