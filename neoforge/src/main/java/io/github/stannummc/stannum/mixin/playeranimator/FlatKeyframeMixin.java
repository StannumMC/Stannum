package io.github.stannummc.stannum.mixin.playeranimator;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "dev.kosmx.playerAnim.api.layered.KeyframeAnimationPlayer$Axis", remap = false)
abstract class FlatKeyframeMixin {}
