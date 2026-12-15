package io.github.stannummc.stannum.mixin.vanilla;

import io.github.stannummc.stannum.worldgen.ChunkFocusTarget;
import io.github.stannummc.stannum.worldgen.ChunkWorkFocus;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ChunkTaskPriorityQueueSorter;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ChunkMap.class, remap = false)
abstract class ChunkMapFocusMixin {
    @Shadow @Final private ServerLevel f_140133_;
    @Shadow @Final private ChunkTaskPriorityQueueSorter f_140141_;
    @Shadow public abstract DistanceManager m_143145_();
    @Shadow private boolean m_140329_(ServerPlayer player) { throw new AssertionError(); }

    @Unique private ChunkWorkFocus stannum$focus;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void stannum$attachChunkFocus(CallbackInfo callback) {
        if (f_140133_.m_7654_() instanceof IntegratedServer) {
            stannum$focus = new ChunkWorkFocus();
            if (f_140141_ instanceof ChunkFocusTarget sorterTarget) {
                sorterTarget.stannum$useFocus(stannum$focus);
            }
            DistanceManager distanceManager = m_143145_();
            if (distanceManager instanceof ChunkFocusTarget distanceTarget) {
                distanceTarget.stannum$useFocus(stannum$focus);
            }
        }
    }

    @Inject(method = "m_140421_()V", at = @At("HEAD"))
    private void stannum$refreshFocusOnTick(CallbackInfo callback) {
        stannum$refreshFocus();
    }

    @Inject(method = "m_140184_", at = @At("HEAD"))
    private void stannum$refreshFocusOnMove(ServerPlayer player, CallbackInfo callback) {
        stannum$refreshFocus();
    }

    @Unique
    private void stannum$refreshFocus() {
        if (stannum$focus == null) {
            return;
        }
        var players = f_140133_.m_6907_();
        if (players.size() != 1 || ((IntegratedServer) f_140133_.m_7654_()).m_6992_()) {
            stannum$focus.update(ChunkWorkFocus.NO_PLAYER);
            return;
        }
        ServerPlayer player = players.get(0);
        long position = m_140329_(player) ? ChunkWorkFocus.NO_PLAYER
                : ChunkPos.m_45589_(player.m_146903_() >> 4, player.m_146907_() >> 4);
        stannum$focus.update(position);
    }
}
