package io.github.stannummc.stannum.mixin.embeddium;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "me.jellysquid.mods.sodium.client.render.chunk.compile.ChunkBufferSorter", remap = false)
abstract class EmbeddiumChunkQuadSortScratchMixin {}
