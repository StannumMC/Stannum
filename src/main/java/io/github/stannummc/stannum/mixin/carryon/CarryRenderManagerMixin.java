package io.github.stannummc.stannum.mixin.carryon;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "tschipp.carryon.common.carry.CarryOnDataManager", priority = 500, remap = false)
abstract class CarryRenderManagerMixin {}
