package io.github.stannummc.stannum.mixin.mermod;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "io.github.thatpreston.mermod.forge.compat.CuriosCompat", priority = 500, remap = false)
abstract class NecklaceLookupMixin {}
