package io.github.stannummc.stannum.mixin.embeddium;

import io.github.stannummc.stannum.compat.embeddium.TerrainFastQueue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(targets = "me.jellysquid.mods.sodium.client.util.collections.DoubleBufferedQueue$QueueImpl", remap = false)
abstract class TerrainWriteQueueMixin implements TerrainFastQueue {
    @Shadow private Object[] elements;
    @Shadow private int readIndex;
    @Shadow private int writeIndex;

    @Shadow
    private void grow(int minimumSize) {}

    @Override
    public Object[] stannum$elements() {
        return this.elements;
    }

    @Override
    public int stannum$readIndex() {
        return this.readIndex;
    }

    @Override
    public void stannum$setReadIndex(int index) {
        this.readIndex = index;
    }

    @Override
    public int stannum$writeIndex() {
        return this.writeIndex;
    }

    @Override
    public void stannum$setWriteIndex(int index) {
        this.writeIndex = index;
    }

    @Override
    public Object[] stannum$growAndGetElements(int minimumSize) {
        this.grow(minimumSize);
        return this.elements;
    }

}
