package io.github.stannummc.stannum.mixin.naturescompass;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.chaosthedude.naturescompass.util.BiomeUtils", remap = false)
abstract class BiomeDisplayNameMixin {}
