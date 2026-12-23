package io.github.stannummc.stannum.mixin.vanilla;

import io.github.stannummc.stannum.compat.embeddium.ChunkMeshingFastCompat;
import net.minecraft.client.renderer.chunk.VisGraph;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import java.util.BitSet;

/**
 * Adds zero-allocation reset support on {@link VisGraph} and serves as the anchor mixin for
 * {@link io.github.stannummc.stannum.engine.terrain.ChunkMeshingCirPatcher#patchVisGraph}.
 */
@Mixin(value = VisGraph.class, priority = 1500, remap = false)
public abstract class VisGraphZeroAllocMixin implements ChunkMeshingFastCompat.VisGraphResettable {
    @Shadow @Final private BitSet f_112953_;
    @Shadow private int f_112955_;

    @Override
    public void stannum$resetVisGraph() {
        this.f_112953_.clear();
        this.f_112955_ = 4096;
    }
}
