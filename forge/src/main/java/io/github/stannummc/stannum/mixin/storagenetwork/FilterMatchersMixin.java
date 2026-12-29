package io.github.stannummc.stannum.mixin.storagenetwork;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.lothrazar.storagenetwork.capability.handler.FilterItemStackHandler", remap = false)
abstract class FilterMatchersMixin {}
