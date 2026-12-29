package io.github.stannummc.stannum.mixin.industrialforegoing;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.buuz135.industrial.block.transportstorage.tile.TransporterTile", remap = false)
abstract class TransporterAugmentsMixin {}
