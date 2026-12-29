package io.github.stannummc.stannum.mixin.skinlayers;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "dev.tr7zw.skinlayers.render.CustomizableModelPart", remap = false)
abstract class CompactSkinVerticesMixin {}
