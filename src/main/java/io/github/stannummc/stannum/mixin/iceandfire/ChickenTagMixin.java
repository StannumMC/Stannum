package io.github.stannummc.stannum.mixin.iceandfire;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.github.alexthe666.iceandfire.event.ServerEvents", remap = false)
abstract class ChickenTagMixin {}
