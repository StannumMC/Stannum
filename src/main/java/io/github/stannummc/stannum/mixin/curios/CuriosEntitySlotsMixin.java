package io.github.stannummc.stannum.mixin.curios;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "top.theillusivec4.curios.common.data.CuriosEntityManager", priority = 500, remap = false)
abstract class CuriosEntitySlotsMixin {}
