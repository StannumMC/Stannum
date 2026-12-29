package io.github.stannummc.stannum.mixin.alexscaves;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.github.alexmodguy.alexscaves.client.event.ClientEvents", priority = 500, remap = false)
abstract class CavesLightSamplerMixin {}
