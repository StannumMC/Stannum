package io.github.stannummc.stannum.mixin.fluxnetworks;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "sonar.fluxnetworks.common.connection.TransferIterator", remap = false)
abstract class TransferLoopMixin {}
