package io.github.stannummc.stannum.mixin.polytone;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "net.mehvahdjukaar.polytone.content.shaders.light.BlockLightSource", remap = false)
abstract class NearestBlockLightsMixin {}
