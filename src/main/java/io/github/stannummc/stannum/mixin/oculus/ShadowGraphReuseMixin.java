package io.github.stannummc.stannum.mixin.oculus;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/**
 * Late-priority (2000) multi-target postApply host for
 * {@link io.github.stannummc.stannum.engine.render.ShadowGraphReusePatcher#patchPostApply}:
 * isolates shadow {@code ChunkRenderList}s per {@code RenderRegion}, reuses valid shadow chunk graphs
 * across conservative camera/sun deltas, and accelerates {@code AdvancedShadowCullingFrustum.testAab}
 * with flat-packed planes and last-rejecting-plane coherence.
 */
@Pseudo
@Mixin(targets = {
        "me.jellysquid.mods.sodium.client.render.chunk.region.RenderRegion",
        "me.jellysquid.mods.sodium.client.render.chunk.RenderSectionManager",
        "net.irisshaders.iris.shadows.frustum.BoxCuller",
        "net.irisshaders.iris.shadows.frustum.advanced.AdvancedShadowCullingFrustum",
        "net.irisshaders.iris.shadows.frustum.advanced.ReversedAdvancedShadowCullingFrustum",
        "net.irisshaders.iris.shadows.frustum.fallback.BoxCullingFrustum"
}, priority = 2000, remap = false)
public abstract class ShadowGraphReuseMixin {
}
