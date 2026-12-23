package io.github.stannummc.stannum.compat;

import io.github.stannummc.stannum.engine.BytecodeProbe;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * Allocation-free math helpers and {@link BytecodeProbe} contract verification for Citadel's
 * {@code AbstractPathJob} ({@code citadel 2.6.1 - 2.6.3+}).
 */
public final class CitadelPathfindingCompat {
    public static final String PROPERTY = "stannum.citadelFastPathfinding";
    public static final String PATH_JOB_CLASS =
            "com.github.alexthe666.citadel.server.entity.pathfinding.raycoms.pathjobs.AbstractPathJob";
    private static final String MNODE_DESC =
            "Lcom/github/alexthe666/citadel/server/entity/pathfinding/raycoms/MNode;";
    private static final String SURFACE_TYPE_CLASS =
            "com.github.alexthe666.citadel.server.entity.pathfinding.raycoms.SurfaceType";
    private static final String SURFACE_TYPE_DESC =
            "Lcom/github/alexthe666/citadel/server/entity/pathfinding/raycoms/SurfaceType;";
    private static final String BLOCK_POS_DESC = "Lnet/minecraft/core/BlockPos;";
    private static final String BLOCK_STATE_DESC = "Lnet/minecraft/world/level/block/state/BlockState;";

    private CitadelPathfindingCompat() {}

    /**
     * Exact zero-allocation replacement for {@code AbstractPathJob#getXZFacing(BlockPos, BlockPos)}:
     * computes {@code neighbor - pos} in integer coordinates without allocating {@code BlockPos#subtract}.
     */
    public static Direction getXZFacing(BlockPos pos, BlockPos neighbor) {
        int dx = neighbor.m_123341_() - pos.m_123341_();
        int dz = neighbor.m_123343_() - pos.m_123343_();
        return Direction.m_122372_((float) dx, 0.0F, (float) dz);
    }

    /**
     * Exact {@code AbstractPathJob#computeNodeKey(BlockPos)} hash directly from {@code (x, y, z)}.
     */
    public static int computeNodeKey(int x, int y, int z) {
        return ((x & 0xFFF) << 20) | ((y & 0xFF) << 12) | (z & 0xFFF);
    }

    public static boolean isCompatible(BytecodeProbe probe) {
        if (probe == null) {
            return false;
        }
        return probe.hasClass(PATH_JOB_CLASS)
                && probe.hasClass(SURFACE_TYPE_CLASS)
                && probe.hasField(PATH_JOB_CLASS, "start", BLOCK_POS_DESC)
                && probe.hasField(PATH_JOB_CLASS, "world", "Lnet/minecraft/world/level/LevelReader;")
                && probe.hasField(PATH_JOB_CLASS, "nodesOpen", "Ljava/util/Queue;")
                && probe.hasField(PATH_JOB_CLASS, "nodesVisited", "Ljava/util/Map;")
                && probe.hasField(PATH_JOB_CLASS, "passabilityNavigator",
                "Lcom/github/alexthe666/citadel/server/entity/pathfinding/raycoms/IPassabilityNavigator;")
                && probe.hasField(PATH_JOB_CLASS, "allowJumpPointSearchTypeWalk", "Z")
                && probe.hasField(PATH_JOB_CLASS, "entitySizeXZStart", "I")
                && probe.hasField(PATH_JOB_CLASS, "entitySizeXZEnd", "I")
                && probe.hasField(PATH_JOB_CLASS, "entitySizeY", "I")
                && probe.hasField(PATH_JOB_CLASS, "pathingOptions",
                "Lcom/github/alexthe666/citadel/server/entity/pathfinding/raycoms/PathingOptions;")
                && probe.hasField(PATH_JOB_CLASS, "maxJumpHeight", "D")
                && probe.hasField(PATH_JOB_CLASS, "maxNavigableGroundDist", "I")
                && probe.hasMethod(PATH_JOB_CLASS, "getXZFacing",
                "(" + BLOCK_POS_DESC + BLOCK_POS_DESC + ")Lnet/minecraft/core/Direction;")
                && probe.hasMethod(PATH_JOB_CLASS, "search", "()Lnet/minecraft/world/level/pathfinder/Path;")
                && probe.hasMethod(PATH_JOB_CLASS, "walkCurrentNode", "(" + MNODE_DESC + ")V")
                && probe.hasMethod(PATH_JOB_CLASS, "onLadderGoingDown",
                "(" + MNODE_DESC + BLOCK_POS_DESC + ")Z")
                && probe.hasMethod(PATH_JOB_CLASS, "walk",
                "(" + MNODE_DESC + BLOCK_POS_DESC + ")Z")
                && probe.hasMethod(PATH_JOB_CLASS, "getGroundHeight",
                "(" + MNODE_DESC + BLOCK_POS_DESC + ")I")
                && probe.hasMethod(PATH_JOB_CLASS, "handleNotStanding",
                "(" + MNODE_DESC + BLOCK_POS_DESC + BLOCK_STATE_DESC + ")I")
                && probe.hasMethod(PATH_JOB_CLASS, "checkDrop",
                "(" + MNODE_DESC + BLOCK_POS_DESC + "Z)I")
                && probe.hasMethod(PATH_JOB_CLASS, "handleInLiquid",
                "(" + BLOCK_POS_DESC + BLOCK_STATE_DESC + "Z)I")
                && probe.hasMethod(PATH_JOB_CLASS, "handleTargetNotPassable",
                "(" + MNODE_DESC + BLOCK_POS_DESC + BLOCK_STATE_DESC + ")I")
                && probe.hasMethod(PATH_JOB_CLASS, "checkHeadBlock",
                "(" + MNODE_DESC + BLOCK_POS_DESC + ")Z")
                && probe.hasMethod(PATH_JOB_CLASS, "isPassable",
                "(" + BLOCK_STATE_DESC + BLOCK_POS_DESC + MNODE_DESC + ")Z")
                && probe.hasMethod(PATH_JOB_CLASS, "isPassable",
                "(" + BLOCK_POS_DESC + MNODE_DESC + ")Z")
                && probe.hasMethod(PATH_JOB_CLASS, "isPassableBBFull",
                "(" + BLOCK_POS_DESC + MNODE_DESC + ")Z")
                && probe.hasMethod(PATH_JOB_CLASS, "isPassableBB",
                "(" + BLOCK_POS_DESC + BLOCK_POS_DESC + MNODE_DESC + ")Z")
                && probe.hasMethod(PATH_JOB_CLASS, "isPassableBBDown",
                "(" + BLOCK_POS_DESC + BLOCK_POS_DESC + MNODE_DESC + ")Z")
                && probe.hasMethod(PATH_JOB_CLASS, "isFlyable",
                "(" + BLOCK_STATE_DESC + BLOCK_POS_DESC + MNODE_DESC + ")" + SURFACE_TYPE_DESC)
                && probe.hasMethod(PATH_JOB_CLASS, "isWalkableSurface",
                "(" + BLOCK_STATE_DESC + BLOCK_POS_DESC + ")" + SURFACE_TYPE_DESC)
                && probe.hasMethod(SURFACE_TYPE_CLASS, "getSurfaceType",
                "(Lnet/minecraft/world/level/BlockGetter;" + BLOCK_STATE_DESC + BLOCK_POS_DESC + ")"
                        + SURFACE_TYPE_DESC)
                && probe.hasMethod(SURFACE_TYPE_CLASS, "isWater",
                "(Lnet/minecraft/world/level/LevelReader;" + BLOCK_POS_DESC + ")Z");
    }
}
