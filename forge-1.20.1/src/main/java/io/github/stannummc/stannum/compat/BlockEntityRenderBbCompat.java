package io.github.stannummc.stannum.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * Safe per-instance {@link AABB} cache helper for Forge's default
 * {@code IForgeBlockEntity.getRenderBoundingBox()} on {@link BlockEntity}.
 *
 * <p>Only caches when the block entity is attached to a level, uses an immutable {@link BlockPos},
 * and its block reports static shape ({@code !block.hasDynamicShape()}), which matches vanilla
 * {@code BlockStateBase.getCollisionShape}'s own precomputed cache guarantee. Subclasses overriding
 * {@code getRenderBoundingBox()} bypass this completely via normal virtual dispatch.
 *
 * <p>Kill-switch: {@code -Dstannum.berRenderBbCache=false}.
 */
public final class BlockEntityRenderBbCompat {
    public static final String PROPERTY = "stannum.berRenderBbCache";

    private static final boolean ENABLED = Boolean.parseBoolean(System.getProperty(PROPERTY, "true"));

    /**
     * Immutable safely-published tuple storing the exact {@link BlockState} and {@link BlockPos}
     * identity used to compute {@link #aabb}. Holds no reference to {@code Level} or {@code Chunk}.
     */
    public static final class Entry {
        public final BlockState state;
        public final BlockPos pos;
        public final AABB aabb;

        public Entry(BlockState state, BlockPos pos, AABB aabb) {
            this.state = state;
            this.pos = pos;
            this.aabb = aabb;
        }
    }

    private BlockEntityRenderBbCompat() {}

    public static boolean isEnabled() {
        return ENABLED;
    }

    /**
     * Returns {@code true} iff {@code aabb} is safe to cache for {@code (be, state, pos)}.
     */
    public static boolean shouldCache(BlockEntity be, BlockState state, BlockPos pos, AABB aabb) {
        if (!ENABLED || be == null || state == null || pos == null || aabb == null) {
            return false;
        }
        // Only cache once attached to a real level and with an immutable BlockPos (never MutableBlockPos).
        if (be.m_58904_() == null || pos.getClass() != BlockPos.class) {
            return false;
        }
        Block block = state.m_60734_();
        return block != null && !block.m_49967_();
    }
}
