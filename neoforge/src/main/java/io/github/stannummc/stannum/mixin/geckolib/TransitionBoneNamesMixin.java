package io.github.stannummc.stannum.mixin.geckolib;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "software.bernie.geckolib.animation.AnimationController", remap = false)
abstract class TransitionBoneNamesMixin {}
