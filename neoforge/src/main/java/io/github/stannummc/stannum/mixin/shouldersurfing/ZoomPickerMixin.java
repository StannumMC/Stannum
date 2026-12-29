package io.github.stannummc.stannum.mixin.shouldersurfing;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "com.github.exopandora.shouldersurfing.client.world.phys.ObjectPicker", remap = false)
abstract class ZoomPickerMixin {}
