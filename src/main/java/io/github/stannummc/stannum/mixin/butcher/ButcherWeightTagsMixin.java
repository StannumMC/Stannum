package io.github.stannummc.stannum.mixin.butcher;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "net.mcreator.butcher.procedures.ItemcarryweightProcedure", priority = 500, remap = false)
abstract class ButcherWeightTagsMixin {}
