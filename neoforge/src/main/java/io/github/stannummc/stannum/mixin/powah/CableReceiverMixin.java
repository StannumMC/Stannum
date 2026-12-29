package io.github.stannummc.stannum.mixin.powah;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "owmii.powah.block.cable.CableTile", remap = false)
abstract class CableReceiverMixin {}
