package io.github.stannummc.stannum.mixin.geckolib;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "software.bernie.geckolib.core.animation.AnimationController", priority = 500, remap = false)
abstract class GeckoTransitionTracksMixin {}
