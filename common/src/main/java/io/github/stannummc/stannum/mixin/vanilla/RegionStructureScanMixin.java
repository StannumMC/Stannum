package io.github.stannummc.stannum.mixin.vanilla;

import io.github.stannummc.stannum.compat.OptimizationWarnings;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.nbt.StreamTagVisitor;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionFileStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.file.Files;
import java.nio.file.Path;

@Mixin(value = RegionFileStorage.class, remap = false)
abstract class RegionStructureScanMixin {
    @Unique private static volatile boolean stannum$regionProbeEnabled = true;
    @Shadow @Final private Path f_63700_;
    @Shadow @Final private Long2ObjectLinkedOpenHashMap<RegionFile> f_63699_;

    @Inject(method = "m_196956_(Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/nbt/StreamTagVisitor;)V",
            at = @At("HEAD"), cancellable = true)
    private void stannum$skipMissingRegion(ChunkPos pos, StreamTagVisitor visitor, CallbackInfo callback) {
        if (!stannum$regionProbeEnabled) {
            return;
        }
        boolean missing;
        try {
            int x = pos.m_45610_();
            int z = pos.m_45612_();
            // This read-only scan runs after IOWorker checks pending writes.
            missing = !f_63699_.containsKey(ChunkPos.m_45589_(x, z))
                    && Files.notExists(f_63700_.resolve("r." + x + "." + z + ".mca"));
        } catch (RuntimeException | LinkageError failure) {
            stannum$regionProbeEnabled = false;
            OptimizationWarnings.fallback("regionStructureScan", pos.toString(), failure);
            return;
        }
        if (missing) {
            callback.cancel();
        }
    }
}
