package io.github.stannummc.stannum.mixin.tacztest;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.yongye.tacztest.util.StarsClientMirror", remap = false)
abstract class RulebreakerStarsLookupMixin {}
