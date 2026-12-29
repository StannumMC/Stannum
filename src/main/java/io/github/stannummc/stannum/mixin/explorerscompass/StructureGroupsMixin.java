package io.github.stannummc.stannum.mixin.explorerscompass;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.chaosthedude.explorerscompass.util.StructureUtils", remap = false)
abstract class StructureGroupsMixin {}
