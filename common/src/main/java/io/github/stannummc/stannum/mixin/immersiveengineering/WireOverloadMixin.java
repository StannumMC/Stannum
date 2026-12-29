package io.github.stannummc.stannum.mixin.immersiveengineering;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "blusunrize.immersiveengineering.api.wires.localhandlers.EnergyTransferHandler", remap = false)
abstract class WireOverloadMixin {}
