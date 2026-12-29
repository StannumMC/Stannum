package io.github.stannummc.stannum.mixin.fusion;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "com.supermartijn642.fusion.texture.types.connecting.TextureOrientation", remap = false)
abstract class VertexPermutationMixin {}
