package io.github.stannummc.stannum.mixin.embeddium;

import it.unimi.dsi.fastutil.ints.Int2ReferenceMap;
import it.unimi.dsi.fastutil.ints.Int2ReferenceOpenHashMap;
import me.jellysquid.mods.sodium.client.world.cloned.ClonedChunkSection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

@Mixin(value = ClonedChunkSection.class, remap = false)
abstract class ClonedSectionBlockEntitiesMixin {
    @Unique
    private static int stannum$localBlockIndex(int x, int y, int z) {
        return (y << 8) | (z << 4) | x;
    }

    @Inject(method = "copyBlockEntities(Lnet/minecraft/world/level/chunk/LevelChunk;"
            + "Lnet/minecraft/core/SectionPos;)Lit/unimi/dsi/fastutil/ints/Int2ReferenceMap;",
            at = @At("HEAD"), cancellable = true)
    private static void stannum$fastCopyBlockEntities(
            LevelChunk chunk, SectionPos sectionPos,
            CallbackInfoReturnable<Int2ReferenceMap<BlockEntity>> callback) {
        if (chunk == null || sectionPos == null) {
            return;
        }
        Map<BlockPos, BlockEntity> blockEntities = chunk.m_62954_();
        if (blockEntities.isEmpty()) {
            callback.setReturnValue(null);
            return;
        }
        int sectionX = sectionPos.m_123341_();
        int sectionY = sectionPos.m_123342_();
        int sectionZ = sectionPos.m_123343_();
        Int2ReferenceOpenHashMap<BlockEntity> copied = null;
        for (Map.Entry<BlockPos, BlockEntity> entry : blockEntities.entrySet()) {
            BlockPos pos = entry.getKey();
            if (pos != null
                    && (pos.m_123342_() >> 4) == sectionY
                    && (pos.m_123341_() >> 4) == sectionX
                    && (pos.m_123343_() >> 4) == sectionZ) {
                if (copied == null) {
                    copied = new Int2ReferenceOpenHashMap<>();
                }
                copied.put(stannum$localBlockIndex(
                        pos.m_123341_() & 15,
                        pos.m_123342_() & 15,
                        pos.m_123343_() & 15), entry.getValue());
            }
        }
        if (copied != null) {
            copied.trim();
        }
        callback.setReturnValue(copied);
    }
}
