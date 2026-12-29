package io.github.stannummc.stannum.mixin.jade;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "snownee.jade.overlay.OverlayRenderer", priority = 500, remap = false)
abstract class JadeBackgroundMixin {}
