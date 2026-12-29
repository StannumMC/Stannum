package io.github.stannummc.stannum.mixin.apotheosis;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "dev.shadowsoffire.apotheosis.client.BeamRenderer", remap = false)
abstract class BeamTypesMixin {}
