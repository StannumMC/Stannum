package io.github.stannummc.stannum.mixin.quark;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "org.violetmoon.quark.content.mobs.entity.Shiba", priority = 500, remap = false)
abstract class QuarkShibaSightMixin {}
