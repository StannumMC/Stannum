package io.github.stannummc.stannum.mixin.vanilla;

import io.github.stannummc.stannum.worldgen.ChunkFocusTarget;
import io.github.stannummc.stannum.worldgen.ChunkWorkFocus;
import net.minecraft.server.level.ChunkTaskPriorityQueueSorter;
import net.minecraft.server.level.DistanceManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(value = DistanceManager.class, remap = false)
abstract class DistanceManagerFocusMixin implements ChunkFocusTarget {
    @Shadow @Final ChunkTaskPriorityQueueSorter f_140766_;

    @Unique private volatile ChunkWorkFocus stannum$focus;

    @Override
    public void stannum$useFocus(ChunkWorkFocus focus) {
        this.stannum$focus = focus;
        if (this.f_140766_ instanceof ChunkFocusTarget sorterTarget) {
            sorterTarget.stannum$useFocus(focus);
        }
    }

    @Override
    public ChunkWorkFocus stannum$focus() {
        return this.stannum$focus;
    }
}
