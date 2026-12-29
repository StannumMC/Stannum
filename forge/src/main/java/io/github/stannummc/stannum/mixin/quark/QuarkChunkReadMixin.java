package io.github.stannummc.stannum.mixin.quark;

import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = LevelChunk.class, priority = 500, remap = false)
abstract class QuarkChunkReadMixin {}
