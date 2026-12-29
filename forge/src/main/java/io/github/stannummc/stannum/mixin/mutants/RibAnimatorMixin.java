package io.github.stannummc.stannum.mixin.mutants;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "fuzs.mutantmonsters.client.animation.Animator", priority = 500, remap = false)
abstract class RibAnimatorMixin {}
