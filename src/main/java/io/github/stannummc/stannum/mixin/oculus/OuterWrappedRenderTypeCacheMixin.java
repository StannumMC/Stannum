package io.github.stannummc.stannum.mixin.oculus;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/**
 * Late-priority (2000) postApply host caching Iris/Mekalus
 * {@code OuterWrappedRenderType.wrapExactlyOnce} wrapper + lambda allocations via
 * {@link io.github.stannummc.stannum.engine.render.EmfEtfCachePatcher#patchPostApply}.
 */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.layer.OuterWrappedRenderType", priority = 2000, remap = false)
public abstract class OuterWrappedRenderTypeCacheMixin {
}
