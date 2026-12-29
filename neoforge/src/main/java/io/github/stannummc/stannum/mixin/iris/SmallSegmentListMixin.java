package io.github.stannummc.stannum.mixin.iris;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "net.irisshaders.batchedentityrendering.impl.FullyBufferedMultiBufferSource", remap = false)
abstract class SmallSegmentListMixin {}
