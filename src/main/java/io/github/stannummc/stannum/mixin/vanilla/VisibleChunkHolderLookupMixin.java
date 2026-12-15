package io.github.stannummc.stannum.mixin.vanilla;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Arrays;

@Mixin(value = ChunkMap.class, remap = false)
abstract class VisibleChunkHolderLookupMixin {
    @Shadow @Final private ServerLevel f_140133_;

    @Unique private Long2ObjectLinkedOpenHashMap<ChunkHolder> stannum$visibleSnapshot;
    @Unique private final long[] stannum$visibleKeys = new long[16];
    @Unique private final ChunkHolder[] stannum$visibleHolders = new ChunkHolder[16];

    @Inject(method = "m_140324_()Z", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD,
            target = "Lnet/minecraft/server/level/ChunkMap;f_140130_:Lit/unimi/dsi/fastutil/longs/Long2ObjectLinkedOpenHashMap;",
            shift = At.Shift.AFTER), require = 0)
    private void stannum$releasePreviousSnapshot(CallbackInfoReturnable<Boolean> callback) {
        if (f_140133_.m_7654_().m_18695_()) {
            stannum$clearVisibleSnapshot();
        }
    }

    @Redirect(method = "m_140327_(J)Lnet/minecraft/server/level/ChunkHolder;",
            at = @At(value = "INVOKE", target = "Lit/unimi/dsi/fastutil/longs/Long2ObjectLinkedOpenHashMap;get(J)Ljava/lang/Object;"),
            require = 0)
    private Object stannum$reuseVisibleHolder(Long2ObjectLinkedOpenHashMap<ChunkHolder> snapshot, long key) {
        if (!f_140133_.m_7654_().m_18695_()) {
            return snapshot.get(key);
        }
        // ChunkMap republishes a clone on promotion. Callers still check the holder's live ticket state.
        if (snapshot != stannum$visibleSnapshot) {
            if (stannum$visibleSnapshot != null) stannum$clearVisibleSnapshot();
            stannum$visibleSnapshot = snapshot;
        }
        // Low bits of each chunk coordinate keep a 4-by-4 neighborhood in distinct slots.
        int slot = ((int) key & 3) | (((int) (key >>> 32) & 3) << 2);
        ChunkHolder holder = stannum$visibleHolders[slot];
        if (holder == null || key != stannum$visibleKeys[slot]) {
            holder = snapshot.get(key);
            stannum$visibleKeys[slot] = key;
            stannum$visibleHolders[slot] = holder;
        }
        return holder;
    }

    @Unique
    private void stannum$clearVisibleSnapshot() {
        Arrays.fill(stannum$visibleHolders, null);
        stannum$visibleSnapshot = null;
    }
}
