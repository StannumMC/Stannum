package io.github.stannummc.stannum.mixin.betterf3;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "me.cominixo.betterf3.modules.MiscRightModule", remap = false)
abstract class DebugLinePositionMixin {}
