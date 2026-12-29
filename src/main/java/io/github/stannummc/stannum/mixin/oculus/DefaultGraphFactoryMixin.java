package io.github.stannummc.stannum.mixin.oculus;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "net.irisshaders.batchedentityrendering.impl.ordering.GraphTranslucencyRenderOrderManager", remap = false)
abstract class DefaultGraphFactoryMixin {}
