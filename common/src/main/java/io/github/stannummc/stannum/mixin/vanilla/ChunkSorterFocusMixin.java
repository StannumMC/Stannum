package io.github.stannummc.stannum.mixin.vanilla;

import io.github.stannummc.stannum.worldgen.ChunkFocusTarget;
import io.github.stannummc.stannum.worldgen.ChunkWorkFocus;
import net.minecraft.server.level.ChunkTaskPriorityQueue;
import net.minecraft.server.level.ChunkTaskPriorityQueueSorter;
import net.minecraft.util.thread.ProcessorHandle;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import java.util.Map;

@Mixin(value = ChunkTaskPriorityQueueSorter.class, remap = false)
abstract class ChunkSorterFocusMixin implements ChunkFocusTarget {
    @Shadow @Final private Map<ProcessorHandle<?>, ? extends ChunkTaskPriorityQueue<?>> f_140550_;

    @Unique private volatile ChunkWorkFocus stannum$focus;

    @Override
    public void stannum$useFocus(ChunkWorkFocus focus) {
        this.stannum$focus = focus;
        for (var queue : f_140550_.values()) {
            if (queue instanceof ChunkFocusTarget target) {
                target.stannum$useFocus(focus);
            }
        }
    }

    @Override
    public ChunkWorkFocus stannum$focus() {
        return this.stannum$focus;
    }
}
