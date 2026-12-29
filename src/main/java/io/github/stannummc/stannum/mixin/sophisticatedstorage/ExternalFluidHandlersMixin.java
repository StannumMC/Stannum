package io.github.stannummc.stannum.mixin.sophisticatedstorage;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "net.p3pp3rf1y.sophisticatedstorage.block.ControllerBlockEntity", remap = false)
abstract class ExternalFluidHandlersMixin {}
