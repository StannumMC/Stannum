package io.github.stannummc.stannum.mixin.melodies;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "immersive_melodies.client.animation.EntityModelAnimator", priority = 500, remap = false)
abstract class MelodiesInstrumentMixin {}
