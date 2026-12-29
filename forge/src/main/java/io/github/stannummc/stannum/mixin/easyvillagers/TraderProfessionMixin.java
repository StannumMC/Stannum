package io.github.stannummc.stannum.mixin.easyvillagers;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "de.maxhenkel.easyvillagers.blocks.tileentity.TraderTileentityBase", priority = 500, remap = false)
abstract class TraderProfessionMixin {}
