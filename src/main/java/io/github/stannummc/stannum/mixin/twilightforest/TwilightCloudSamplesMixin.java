package io.github.stannummc.stannum.mixin.twilightforest;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "twilightforest.client.CloudEvents", priority = 500, remap = false)
abstract class TwilightCloudSamplesMixin {}
