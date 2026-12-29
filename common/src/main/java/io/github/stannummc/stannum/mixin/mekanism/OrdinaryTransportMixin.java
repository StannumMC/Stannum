package io.github.stannummc.stannum.mixin.mekanism;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "mekanism.common.content.transporter.TransporterPathfinder", remap = false)
abstract class OrdinaryTransportMixin {}
