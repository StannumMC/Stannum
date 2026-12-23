package io.github.stannummc.stannum.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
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
                                Block ward, CallbackInfoReturnable<Boolean> result) {
        if (!(provider instanceof Index index)) return false;
        var chunks = index.stannum$wardChunkMap();
        if (!chunks.isEmpty() && containsWard(chunks, center, spawn, ward)) {
            result.setReturnValue(false);
        }
        return true;
    }

    static boolean containsWard(Map<ChunkPos, HashMap<Block, HashSet<BlockPos>>> chunks, ChunkPos center,
                                BlockPos spawn, Block ward) {
        int x = center.x;
        int z = center.z;
        if (chunks.size() < 81) {
            for (var entry : chunks.entrySet()) {
                ChunkPos chunk = entry.getKey();
                if (Math.abs(chunk.x - x) <= 4 && Math.abs(chunk.z - z) <= 4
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
            if (Math.abs(position.getX() - spawn.getX()) < 64
                    && Math.abs(position.getY() - spawn.getY()) < 64
                    && Math.abs(position.getZ() - spawn.getZ()) < 64) return true;
        }
        return false;
    }
}
