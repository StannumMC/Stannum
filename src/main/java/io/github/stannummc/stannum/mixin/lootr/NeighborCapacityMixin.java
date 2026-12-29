package io.github.stannummc.stannum.mixin.lootr;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "noobanidus.mods.lootr.block.entities.TileTicker", remap = false)
abstract class NeighborCapacityMixin {}
