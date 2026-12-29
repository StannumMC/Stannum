package io.github.stannummc.stannum.mixin.notenoughanimations;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "dev.tr7zw.notenoughanimations.logic.PlayerTransformer", remap = false)
abstract class PlayerAngleMixin {}
