package io.github.stannummc.stannum.mixin.embeddium;

import io.github.stannummc.stannum.config.PerformanceSettings;
import it.unimi.dsi.fastutil.longs.Long2ReferenceLinkedOpenHashMap;
import me.jellysquid.mods.sodium.client.world.cloned.ClonedChunkSection;
import me.jellysquid.mods.sodium.client.world.cloned.ClonedChunkSectionCache;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ClonedChunkSectionCache.class, remap = false)
abstract class ClonedSectionExpiryMixin {
    @Shadow @Final private static long MAX_CACHE_DURATION;
    @Shadow @Final private Long2ReferenceLinkedOpenHashMap<ClonedChunkSection> positionToEntry;
    @Shadow private long time;

    @ModifyConstant(method = "acquire", constant = @Constant(intValue = 512))
    private int stannum$clonedSectionLimit(int original) {
        return PerformanceSettings.active().clonedSectionCacheLimit();
    }

    @Inject(method = "cleanup()V", at = @At("HEAD"), cancellable = true)
    private void stannum$expireOldestFirst(CallbackInfo callback) {
        time = System.nanoTime();
        int limit = PerformanceSettings.active().clonedSectionCacheLimit();
        // Both cache hits and inserts move to the end with the current timestamp.
        while (!positionToEntry.isEmpty()) {
            var oldest = positionToEntry.get(positionToEntry.firstLongKey());
            if (positionToEntry.size() <= limit && time - oldest.getLastUsedTimestamp() <= MAX_CACHE_DURATION) {
                break;
            }
            positionToEntry.removeFirst();
        }
        callback.cancel();
    }
}
