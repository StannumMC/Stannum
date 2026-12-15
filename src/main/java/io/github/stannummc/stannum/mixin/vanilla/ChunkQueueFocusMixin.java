package io.github.stannummc.stannum.mixin.vanilla;

import com.mojang.datafixers.util.Either;
import io.github.stannummc.stannum.config.PerformanceSettings;
import io.github.stannummc.stannum.worldgen.ChunkFocusTarget;
import io.github.stannummc.stannum.worldgen.ChunkWorkFocus;
import io.github.stannummc.stannum.worldgen.NearChunkOrder;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.server.level.ChunkTaskPriorityQueue;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

@Mixin(value = ChunkTaskPriorityQueue.class, remap = false)
abstract class ChunkQueueFocusMixin<T> implements ChunkFocusTarget {
    @Shadow @Final private List<Long2ObjectLinkedOpenHashMap<List<Optional<T>>>> f_140509_;
    @Shadow private volatile int f_140510_;
    @Shadow @Final private LongSet f_140512_;
    @Shadow @Final private int f_140513_;
    @Shadow public abstract boolean m_201908_();
    @Shadow private Either<T, Runnable> m_140527_(long position, Optional<T> task) { throw new AssertionError(); }

    @Unique private volatile ChunkWorkFocus stannum$focus;
    @Unique private NearChunkOrder stannum$nearOrder;

    @Override
    public void stannum$useFocus(ChunkWorkFocus focus) {
        stannum$nearOrder = new NearChunkOrder();
        stannum$focus = focus;
    }

    @Override
    public ChunkWorkFocus stannum$focus() {
        return stannum$focus;
    }

    @Inject(method = "m_140518_", at = @At("HEAD"), cancellable = true)
    private void stannum$fastLaneNearChunkWhenThrottled(
            CallbackInfoReturnable<Stream<Either<T, Runnable>>> callback) {
        int acquiredCount = this.f_140512_.size();
        if (acquiredCount < this.f_140513_) {
            return;
        }
        ChunkWorkFocus focus = this.stannum$focus;
        if (focus != null
                && this.stannum$nearOrder != null
                && this.f_140513_ >= NearChunkOrder.FAST_LANE_MIN_CAPACITY
                && this.f_140513_ <= Integer.MAX_VALUE - NearChunkOrder.FAST_LANE_EXTRA_SLOTS
                && acquiredCount < this.f_140513_ + NearChunkOrder.FAST_LANE_EXTRA_SLOTS
                && this.m_201908_()) {
            long player = focus.position();
            if (player != ChunkWorkFocus.NO_PLAYER) {
                Long2ObjectLinkedOpenHashMap<List<Optional<T>>> bucket = this.f_140509_.get(this.f_140510_);
                if (!bucket.isEmpty()) {
                    long selected = this.stannum$nearOrder.findFastLaneNear(
                            bucket,
                            player,
                            PerformanceSettings.active().nearChunkLookahead(),
                            NearChunkOrder.FAST_LANE_RADIUS);
                    if (selected != ChunkWorkFocus.NO_PLAYER) {
                        List<Optional<T>> tasks = selected == bucket.firstLongKey()
                                ? bucket.removeFirst()
                                : bucket.remove(selected);
                        if (tasks != null) {
                            while (this.m_201908_() && this.f_140509_.get(this.f_140510_).isEmpty()) {
                                this.f_140510_++;
                            }
                            callback.setReturnValue(tasks.stream().map(task -> this.m_140527_(selected, task)));
                            return;
                        }
                    }
                }
            }
        }
        callback.setReturnValue(null);
    }

    @Redirect(method = "m_140518_", at = @At(value = "INVOKE",
            target = "Lit/unimi/dsi/fastutil/longs/Long2ObjectLinkedOpenHashMap;firstLongKey()J"))
    private long stannum$preferNearbyWork(Long2ObjectLinkedOpenHashMap<?> queue) {
        ChunkWorkFocus focus = stannum$focus;
        if (focus == null || stannum$nearOrder == null) {
            return queue.firstLongKey();
        }
        long player = focus.position();
        if (player == ChunkWorkFocus.NO_PLAYER) {
            return queue.firstLongKey();
        }
        long first = queue.firstLongKey();
        long selected = stannum$nearOrder.first(queue, first, player, PerformanceSettings.active().nearChunkLookahead());
        if (selected != first) {
            // Vanilla removes the first entry next and runs the entire group in order.
            queue.getAndMoveToFirst(selected);
        }
        return selected;
    }
}
