package io.github.stannummc.stannum.mixin.oculus;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "net.irisshaders.iris.pipeline.FinalPassRenderer", remap = false)
abstract class FinalPassBarrierMixin {}
