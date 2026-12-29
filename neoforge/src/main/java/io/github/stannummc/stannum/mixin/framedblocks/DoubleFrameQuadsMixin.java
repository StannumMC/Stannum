package io.github.stannummc.stannum.mixin.framedblocks;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "xfacthd.framedblocks.client.model.FramedDoubleBlockModel", remap = false)
abstract class DoubleFrameQuadsMixin {}
