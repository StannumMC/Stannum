package io.github.stannummc.stannum.mixin.embeddium;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "org.embeddedt.embeddium.render.chunk.sorting.TranslucentQuadAnalyzer", remap = false)
abstract class QuadCenterViewMixin {}
