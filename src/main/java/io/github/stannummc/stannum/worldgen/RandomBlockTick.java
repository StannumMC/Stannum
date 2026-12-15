package io.github.stannummc.stannum.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

public final class RandomBlockTick {
    public static final int RANDOM_INCREMENT = 1013904223;
    private static volatile boolean cropGuardVerified;

    private RandomBlockTick() {}

    @FunctionalInterface
    public interface CropTick {
        void run(Level level, LevelChunk chunk, BlockPos position, BlockState state);
    }

    public static void verifyCropGuard() {
        cropGuardVerified = true;
    }

    public static void run(ServerLevel level, LevelChunkSection section, int baseX, int baseY, int baseZ,
                           ProfilerFiller profiler, int bits, LevelChunk chunk, CropTick cropTick) {
        int x = bits & 15;
        int y = (bits >> 16) & 15;
        int z = (bits >> 8) & 15;
        profiler.m_6180_("randomTick");
        var state = section.m_62982_(x, y, z);
        BlockPos position = null;
        if (state.m_60823_()) {
            position = new BlockPos(baseX + x, baseY + y, baseZ + z);
            state.m_222972_(level, position, level.f_46441_);
        }
        var fluid = state.m_60819_();
        if (cropTick != null && (!cropGuardVerified || state.m_60713_(Blocks.f_50628_))) {
            if (position == null) {
                position = new BlockPos(baseX + x, baseY + y, baseZ + z);
            }
            cropTick.run(level, chunk, position, state);
        }
        if (fluid.m_76187_()) {
            if (position == null) {
                position = new BlockPos(baseX + x, baseY + y, baseZ + z);
            }
            fluid.m_230562_(level, position, level.f_46441_);
        }
        profiler.m_7238_();
    }
}
