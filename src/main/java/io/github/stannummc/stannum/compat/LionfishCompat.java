package io.github.stannummc.stannum.compat;

import com.github.L_Ender.lionfishapi.server.event.StandOnFluidEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.common.MinecraftForge;

/**
 * Shared math and zero-allocation fluid collision helpers for LionfishAPI.
 */
public final class LionfishCompat {
    public static final boolean FAST_MODEL_ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.lionfishFastBoxes", "true"));
    public static final boolean FAST_FLUID_ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.lionfishFastFluid", "true"));

    /**
     * Exact 6 unique integer block offsets produced by {@code floor(base + offset)} across
     * LionfishAPI {@code EntityMixin.fluidCollision}'s 12 {@code double[3]} probe offsets,
     * preserved in exact first-visit order.
     */
    public static final int[][] UNIQUE_FLUID_OFFSETS = {
            {0, 0, 0},
            {0, -1, 0},
            {0, 0, -1},
            {-1, 0, 0},
            {-1, -1, 0},
            {-1, 0, -1}
    };

    private static final int[] FLAT_OFFSETS = {
            0, 0, 0,
            0, -1, 0,
            0, 0, -1,
            -1, 0, 0,
            -1, -1, 0,
            -1, 0, -1
    };

    private static final ThreadLocal<BlockPos.MutableBlockPos> FLUID_POS =
            ThreadLocal.withInitial(BlockPos.MutableBlockPos::new);

    private LionfishCompat() {}

    public static Vec3 resolveFluidCollision(Entity self, Vec3 original) {
        if (original == null || !(self instanceof LivingEntity living) || !(original.f_82480_ <= 0.0D)) {
            return original;
        }
        Level level = living.m_20193_();
        if (level == null) {
            return original;
        }
        BlockPos basePos = living.m_20183_();
        int bx = basePos.m_123341_();
        int by = basePos.m_123342_();
        int bz = basePos.m_123343_();

        BlockPos.MutableBlockPos cursor = FLUID_POS.get();
        double highestValue = original.f_82480_;
        FluidState highestFluid = null;
        VoxelShape entityBoxShape = null;

        for (int i = 0; i < FLAT_OFFSETS.length; i += 3) {
            int px = bx + FLAT_OFFSETS[i];
            int py = by + FLAT_OFFSETS[i + 1];
            int pz = bz + FLAT_OFFSETS[i + 2];
            cursor.m_122178_(px, py, pz);
            FluidState fluidState = level.m_6425_(cursor);
            if (fluidState.m_76178_()) {
                continue;
            }
            if (entityBoxShape == null) {
                entityBoxShape = Shapes.m_83064_(living.m_20191_().m_82400_(0.5D));
            }
            VoxelShape fluidShape = Shapes.m_83144_().m_83216_(
                    (double) px,
                    (double) ((float) py + fluidState.m_76182_()),
                    (double) pz);
            if (Shapes.m_83157_(fluidShape, entityBoxShape, BooleanOp.f_82689_)) {
                double distance = fluidShape.m_83297_(Direction.Axis.Y) - living.m_20186_() - 1.0D;
                if (highestValue < distance) {
                    highestValue = distance;
                    highestFluid = fluidState;
                }
            }
        }

        if (highestFluid == null) {
            return original;
        }
        if (FluidEventBridge.postStandOnFluid(living, highestFluid)) {
            living.f_19789_ = 0.0F;
            living.m_6853_(true);
            return new Vec3(original.f_82479_, highestValue, original.f_82481_);
        }
        return original;
    }

    private static final class FluidEventBridge {
        static boolean postStandOnFluid(LivingEntity living, FluidState fluid) {
            StandOnFluidEvent event = new StandOnFluidEvent(living, fluid);
            MinecraftForge.EVENT_BUS.post(event);
            return event.isCanceled();
        }
    }
}
