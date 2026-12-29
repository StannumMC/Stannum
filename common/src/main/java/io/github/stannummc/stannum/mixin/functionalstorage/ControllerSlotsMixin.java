package io.github.stannummc.stannum.mixin.functionalstorage;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.buuz135.functionalstorage.inventory.ControllerInventoryHandler", remap = false)
abstract class ControllerSlotsMixin {}
