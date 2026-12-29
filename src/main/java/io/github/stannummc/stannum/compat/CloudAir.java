package io.github.stannummc.stannum.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.EmptyFluid;
import net.minecraft.world.level.material.FluidState;

public final class CloudAir {
    public interface Standard {}

    private static final boolean VERIFIED = Standard.class.isAssignableFrom(Level.class)
            && Standard.class.isAssignableFrom(ClientChunkCache.class)
            && Standard.class.isAssignableFrom(LevelChunk.class)
            && Standard.class.isAssignableFrom(Heightmap.Types.class)
            && Standard.class.isAssignableFrom(BlockBehaviour.BlockStateBase.class)
            && Standard.class.isAssignableFrom(FluidState.class)
            && Standard.class.isAssignableFrom(EmptyFluid.class);

    private CloudAir() {}

    /** Used only for the first read of one position in the ten-tick rebuild. */
    public static BlockState eligible(ClientLevel level) {
        if (!VERIFIED || !RenderSystem.isOnRenderThread() || level == null || level.getClass() != ClientLevel.class
                || level.m_7726_().getClass() != ClientChunkCache.class) return null;
        var air = Blocks.f_50016_.m_49966_();
        if (air.getClass() != BlockState.class) return null;
        var fluid = air.m_60819_();
        return fluid != null && fluid.getClass() == FluidState.class && fluid.m_76152_().getClass() == EmptyFluid.class
                ? air : null;
    }
}
