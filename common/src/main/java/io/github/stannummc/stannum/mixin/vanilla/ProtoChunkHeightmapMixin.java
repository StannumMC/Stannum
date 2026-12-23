package io.github.stannummc.stannum.mixin.vanilla;

import net.minecraft.world.level.chunk.ProtoChunk;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = ProtoChunk.class, remap = false)
abstract class ProtoChunkHeightmapMixin {}
