package io.github.stannummc.stannum.mixin.embeddium;

import me.jellysquid.mods.sodium.client.render.chunk.compile.executor.ChunkJob;
import me.jellysquid.mods.sodium.client.render.chunk.compile.executor.ChunkJobCollector;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

@Mixin(value = ChunkJobCollector.class, remap = false)
public interface ChunkJobCollectorAccess {
    @Accessor("budget")
    int stannum$getBudget();

    @Accessor("submitted")
    List<ChunkJob> stannum$getSubmitted();
}
