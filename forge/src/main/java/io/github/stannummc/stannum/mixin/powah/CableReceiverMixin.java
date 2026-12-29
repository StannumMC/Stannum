package io.github.stannummc.stannum.mixin.powah;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "owmii.powah.forge.block.ForgeCableTile", remap = false)
abstract class CableReceiverMixin {}
