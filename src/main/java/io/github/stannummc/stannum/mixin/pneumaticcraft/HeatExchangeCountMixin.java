package io.github.stannummc.stannum.mixin.pneumaticcraft;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "me.desht.pneumaticcraft.common.heat.HeatExchangerLogicTicking", remap = false)
abstract class HeatExchangeCountMixin {}
