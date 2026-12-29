package io.github.stannummc.stannum.mixin.ironchests;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "tech.thatgravyboat.ironchests.client.ChestRenderer", remap = false)
abstract class ChestItemRotationMixin {}
