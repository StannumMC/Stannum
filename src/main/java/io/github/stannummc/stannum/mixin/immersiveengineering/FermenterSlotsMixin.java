package io.github.stannummc.stannum.mixin.immersiveengineering;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "blusunrize.immersiveengineering.common.blocks.multiblocks.logic.FermenterLogic", remap = false)
abstract class FermenterSlotsMixin {}
