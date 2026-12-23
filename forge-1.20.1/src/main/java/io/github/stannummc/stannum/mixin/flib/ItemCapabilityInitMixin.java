package io.github.stannummc.stannum.mixin.flib;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = {
        "com.lothrazar.library.cap.item.EnergyCapabilityItemStack",
        "com.lothrazar.library.cap.item.CapabilityProviderEnergyStack"
}, remap = false)
abstract class ItemCapabilityInitMixin {}
