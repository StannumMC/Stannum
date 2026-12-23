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
import net.neoforged.neoforge.common.NeoForge;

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
        if (original == null || !(self instanceof LivingEntity living) || !(original.y <= 0.0D)) {
            return original;
        }
        Level level = living.getCommandSenderWorld();
        if (level == null) {
            return original;
        }
        BlockPos basePos = living.blockPosition();
        int bx = basePos.getX();
        int by = basePos.getY();
        int bz = basePos.getZ();

        BlockPos.MutableBlockPos cursor = FLUID_POS.get();
        double highestValue = original.y;
        FluidState highestFluid = null;
        VoxelShape entityBoxShape = null;

        for (int i = 0; i < FLAT_OFFSETS.length; i += 3) {
            int px = bx + FLAT_OFFSETS[i];
            int py = by + FLAT_OFFSETS[i + 1];
            int pz = bz + FLAT_OFFSETS[i + 2];
            cursor.set(px, py, pz);
            FluidState fluidState = level.getFluidState(cursor);
            if (fluidState.isEmpty()) {
                continue;
            }
            if (entityBoxShape == null) {
                entityBoxShape = Shapes.create(living.getBoundingBox().inflate(0.5D));
            }
            VoxelShape fluidShape = Shapes.block().move(
                    (double) px,
                    (double) ((float) py + fluidState.getOwnHeight()),
                    (double) pz);
            if (Shapes.joinIsNotEmpty(fluidShape, entityBoxShape, BooleanOp.AND)) {
                double distance = fluidShape.max(Direction.Axis.Y) - living.getY() - 1.0D;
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
            living.fallDistance = 0.0F;
            living.setOnGround(true);
            return new Vec3(original.x, highestValue, original.z);
        }
        return original;
    }

    private static final class FluidEventBridge {
        static boolean postStandOnFluid(LivingEntity living, FluidState fluid) {
            StandOnFluidEvent event = new StandOnFluidEvent(living, fluid);
            NeoForge.EVENT_BUS.post(event);
            return event.isCanceled();
        }
    }
}
