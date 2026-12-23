package io.github.stannummc.stannum.mixin.ironfurnaces;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "ironfurnaces.tileentity.furnaces.BlockIronFurnaceTileBase", remap = false)
abstract class RainbowFurnaceTickMixin {}
