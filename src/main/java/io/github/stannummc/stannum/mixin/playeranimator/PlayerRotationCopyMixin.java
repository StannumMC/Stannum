package io.github.stannummc.stannum.mixin.playeranimator;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "dev.kosmx.playerAnim.api.layered.KeyframeAnimationPlayer", priority = 500, remap = false)
abstract class PlayerRotationCopyMixin {}
