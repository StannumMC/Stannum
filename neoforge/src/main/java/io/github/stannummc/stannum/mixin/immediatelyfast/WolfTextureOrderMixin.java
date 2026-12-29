package io.github.stannummc.stannum.mixin.immediatelyfast;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "net.raphimc.immediatelyfast.feature.core.BatchableBufferSource", remap = false)
abstract class WolfTextureOrderMixin {}
