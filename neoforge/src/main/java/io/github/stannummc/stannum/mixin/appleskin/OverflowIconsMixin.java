package io.github.stannummc.stannum.mixin.appleskin;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "squeek.appleskin.client.HUDOverlayHandler", remap = false)
abstract class OverflowIconsMixin {}
