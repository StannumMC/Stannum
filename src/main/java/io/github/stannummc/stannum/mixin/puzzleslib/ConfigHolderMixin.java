package io.github.stannummc.stannum.mixin.puzzleslib;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "fuzs.puzzleslib.impl.config.ConfigHolderImpl", remap = false)
abstract class ConfigHolderMixin {}
