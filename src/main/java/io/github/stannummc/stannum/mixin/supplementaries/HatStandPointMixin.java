package io.github.stannummc.stannum.mixin.supplementaries;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "net.mehvahdjukaar.supplementaries.client.renderers.entities.models.HatStandModel", priority = 500, remap = false)
abstract class HatStandPointMixin {}
