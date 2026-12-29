package io.github.stannummc.stannum.mixin.oculus;

import io.github.stannummc.stannum.compat.oculus.RenderOrderAssets;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "net.irisshaders.batchedentityrendering.impl.ordering.GraphTranslucencyRenderOrderManager", remap = false)
abstract class KnownFeedbackConsumerMixin implements RenderOrderAssets.VerifiedConsumer {}
