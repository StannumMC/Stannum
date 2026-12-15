package io.github.stannummc.stannum.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.RegistryObject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;

public final class BmdWardScan {
    public interface Index {
        Map<ChunkPos, HashMap<Block, HashSet<BlockPos>>> stannum$wardChunkMap();
    }

    private BmdWardScan() {}

    public static boolean check(Object provider, ChunkPos center, BlockPos spawn,
                                RegistryObject<? extends Block> ward, CallbackInfoReturnable<Boolean> result) {
        if (!(provider instanceof Index index)) return false;
        var chunks = index.stannum$wardChunkMap();
        if (!chunks.isEmpty() && containsWard(chunks, center, spawn, ward.get())) {
            result.setReturnValue(false);
        }
        return true;
    }

    static boolean containsWard(Map<ChunkPos, HashMap<Block, HashSet<BlockPos>>> chunks, ChunkPos center,
                                BlockPos spawn, Block ward) {
        int x = center.f_45578_;
        int z = center.f_45579_;
        if (chunks.size() < 81) {
            for (var entry : chunks.entrySet()) {
                ChunkPos chunk = entry.getKey();
                if (Math.abs(chunk.f_45578_ - x) <= 4 && Math.abs(chunk.f_45579_ - z) <= 4
                        && containsWard(entry.getValue(), spawn, ward)) return true;
            }
            return false;
        }
        for (int cx = x - 4; cx <= x + 4; cx++) {
            for (int cz = z - 4; cz <= z + 4; cz++) {
                if (containsWard(chunks.get(new ChunkPos(cx, cz)), spawn, ward)) return true;
            }
        }
        return false;
    }

    private static boolean containsWard(Map<Block, HashSet<BlockPos>> blocks, BlockPos spawn, Block ward) {
        var positions = blocks == null ? null : blocks.get(ward);
        if (positions == null) return false;
        for (BlockPos position : positions) {
            if (Math.abs(position.m_123341_() - spawn.m_123341_()) < 64
                    && Math.abs(position.m_123342_() - spawn.m_123342_()) < 64
                    && Math.abs(position.m_123343_() - spawn.m_123343_()) < 64) return true;
        }
        return false;
    }
}
