package io.github.stannummc.stannum.mixin.embeddium;

import me.jellysquid.mods.sodium.client.render.chunk.compile.tasks.ChunkBuilderMeshingTask;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Post-apply anchor (priority 1500, running after Mekalus's {@code MixinChunkRenderRebuildTask})
 * eliminating unused non-cancellable {@code CallbackInfoReturnable} allocations inside
 * {@code ChunkBuilderMeshingTask.execute} via
 * {@link io.github.stannummc.stannum.engine.terrain.ChunkMeshingCirPatcher#patchMeshingTask}.
 */
@Mixin(value = ChunkBuilderMeshingTask.class, priority = 1500, remap = false)
abstract class ChunkMeshingZeroCirMixin {}
