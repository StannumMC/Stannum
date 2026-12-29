package io.github.stannummc.stannum.mixin.computercraft;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "dan200.computercraft.core.computer.Environment", remap = false)
abstract class TimerEntriesMixin {}
