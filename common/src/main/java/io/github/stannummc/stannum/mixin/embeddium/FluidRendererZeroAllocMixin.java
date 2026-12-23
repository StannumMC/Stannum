package io.github.stannummc.stannum.mixin.embeddium;

import me.jellysquid.mods.sodium.client.render.chunk.compile.pipeline.FluidRenderer;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Post-apply anchor (priority 1500) eliminating per-fluid-block {@code BlockPos} / {@code ArrayItr} /
 * standing-water {@code Vec3} allocations inside Embeddium's {@code FluidRenderer} via
 * {@link io.github.stannummc.stannum.engine.terrain.ChunkMeshingCirPatcher#patchFluidRenderer}.
 */
@Mixin(value = FluidRenderer.class, priority = 1500, remap = false)
abstract class FluidRendererZeroAllocMixin {}
