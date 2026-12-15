package io.github.stannummc.stannum.mixin.oculus;

import me.jellysquid.mods.sodium.client.render.chunk.compile.tasks.ChunkBuilderMeshingTask;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Post-apply anchor (priority 1500, running after Mekalus's priority-1000 {@code MixinChunkBuilderMeshingTask})
 * that rewrites {@code oculus$overrideRenderTypes} via
 * {@link io.github.stannummc.stannum.compat.oculus.OculusRenderTypePatcher#patchMeshingTask}.
 */
@Mixin(value = ChunkBuilderMeshingTask.class, priority = 1500, remap = false)
abstract class OculusMeshingRenderTypesMixin {}
