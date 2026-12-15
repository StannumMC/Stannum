package io.github.stannummc.stannum.mixin.embeddium;

import me.jellysquid.mods.sodium.client.render.chunk.occlusion.OcclusionCuller;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = OcclusionCuller.class, remap = false)
abstract class TerrainOcclusionQueueMixin {}
