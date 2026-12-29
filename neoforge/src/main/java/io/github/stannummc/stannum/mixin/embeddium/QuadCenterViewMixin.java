package io.github.stannummc.stannum.mixin.embeddium;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "org.embeddedt.embeddium.impl.render.chunk.sorting.TranslucentQuadAnalyzer", remap = false)
abstract class QuadCenterViewMixin {}
