package io.github.stannummc.stannum.mixin.megacells;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "gripe._90.megacells.misc.CompressionChain", remap = false)
abstract class CompressionArithmeticMixin {}
