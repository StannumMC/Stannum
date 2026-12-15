package io.github.stannummc.stannum.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

/** Rainbow furnaces may consult loaded block entities without synchronously loading old registrations. */
public final class LoadedFurnaceLookup {
    private LoadedFurnaceLookup() {}

    public static BlockEntity get(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel server)) return level.m_7702_(pos);
        if (level.m_151570_(pos)) return null;
        LevelChunk chunk = server.m_7726_().m_7131_(pos.m_123341_() >> 4, pos.m_123343_() >> 4);
        return chunk == null ? null : chunk.m_5685_(pos, LevelChunk.EntityCreationType.IMMEDIATE);
    }
}
