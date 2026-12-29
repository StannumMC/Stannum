package io.github.stannummc.stannum.mixin.ftbultimine;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "dev.ftb.mods.ftbultimine.shape.ShapelessShape", priority = 500, remap = false)
abstract class UltimineNeighborMixin {}
