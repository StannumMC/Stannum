package io.github.stannummc.stannum.mixin.epicfight;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "yesman.epicfight.api.animation.Pose", priority = 500, remap = false)
abstract class EpicFightPoseMixin {}
