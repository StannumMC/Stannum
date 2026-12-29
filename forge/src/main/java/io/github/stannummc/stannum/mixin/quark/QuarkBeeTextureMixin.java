package io.github.stannummc.stannum.mixin.quark;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "org.violetmoon.quark.content.client.module.VariantAnimalTexturesModule$Client", priority = 500, remap = false)
abstract class QuarkBeeTextureMixin {}
