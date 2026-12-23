package io.github.stannummc.stannum.mixin.vanilla;

import io.github.stannummc.stannum.worldgen.ChunkFocusTarget;
import io.github.stannummc.stannum.worldgen.ChunkWorkFocus;
import io.github.stannummc.stannum.worldgen.NearChunkOrder;
import it.unimi.dsi.fastutil.HashCommon;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongIterators;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.server.level.DistanceManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets = "net.minecraft.server.level.DistanceManager$PlayerTicketTracker", remap = false)
abstract class PlayerTicketTrackerMixin {
    @Unique private static final int STANNUM_MAX_REORDER_SIZE = 1 << 20;

    @Shadow @Final DistanceManager f_140904_;

    @Unique private long[] stannum$scratch;

    @Redirect(method = "m_6410_()V", at = @At(value = "INVOKE",
            target = "Lit/unimi/dsi/fastutil/longs/LongSet;iterator()Lit/unimi/dsi/fastutil/longs/LongIterator;"))
    private LongIterator stannum$orderTicketUpdates(LongSet toUpdate) {
        int size = toUpdate.size();
        if (size <= NearChunkOrder.TICKET_REORDER_MIN_SIZE
                || size > STANNUM_MAX_REORDER_SIZE
                || !(this.f_140904_ instanceof ChunkFocusTarget focusTarget)) {
            return toUpdate.iterator();
        }
        ChunkWorkFocus focus = focusTarget.stannum$focus();
        if (focus == null) {
            return toUpdate.iterator();
        }
        long player = focus.position();
        if (player == ChunkWorkFocus.NO_PLAYER) {
            return toUpdate.iterator();
        }
        long[] buf = this.stannum$scratch;
        if (buf == null || buf.length < size) {
            buf = new long[Math.max(256, HashCommon.nextPowerOfTwo(size))];
            this.stannum$scratch = buf;
        } else if (buf.length > 16384 && size <= 1024) {
            buf = new long[1024];
            this.stannum$scratch = buf;
        }
        int count = NearChunkOrder.partitionNearFirst(toUpdate, player, NearChunkOrder.TICKET_NEAR_RADIUS, buf);
        return count > 0 ? LongIterators.wrap(buf, 0, count) : toUpdate.iterator();
    }
}
