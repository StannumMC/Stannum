package io.github.stannummc.stannum.mixin.waystones;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "net.blay09.mods.waystones.client.gui.widget.WaystoneButton", priority = 500, remap = false)
abstract class WaystoneDistanceMixin {}
