package io.github.stannummc.stannum.mixin.quark;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "org.violetmoon.quark.content.mobs.entity.Toretoise", priority = 500, remap = false)
abstract class QuarkToretoiseScanMixin {}
