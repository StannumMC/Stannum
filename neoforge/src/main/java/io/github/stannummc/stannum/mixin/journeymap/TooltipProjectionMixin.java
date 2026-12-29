package io.github.stannummc.stannum.mixin.journeymap;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "journeymap.client.ui.minimap.MiniMap", remap = false)
abstract class TooltipProjectionMixin {}
