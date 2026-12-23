package io.github.stannummc.stannum.mixin.citadel;

import com.github.alexthe666.citadel.server.entity.pathfinding.raycoms.IPassabilityNavigator;
import com.github.alexthe666.citadel.server.entity.pathfinding.raycoms.MNode;
import com.github.alexthe666.citadel.server.entity.pathfinding.raycoms.PathfindingConstants;
import com.github.alexthe666.citadel.server.entity.pathfinding.raycoms.PathingOptions;
import com.github.alexthe666.citadel.server.entity.pathfinding.raycoms.SurfaceType;
import com.github.alexthe666.citadel.server.entity.pathfinding.raycoms.pathjobs.AbstractPathJob;
import com.mojang.datafixers.util.Pair;
import io.github.stannummc.stannum.compat.CitadelPathfindingCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.AbstractBannerBlock;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.PressurePlateBlock;
import net.minecraft.world.level.block.SignBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Map;
import java.util.Queue;

/**
 * Eliminates temporary {@link BlockPos} heap allocations inside {@link AbstractPathJob}
 * ({@code getXZFacing}, {@code isPassable}, {@code isPassableBB*}, {@code checkHeadBlock},
 * {@code handleTargetNotPassable}, {@code getGroundHeight}, {@code checkDrop}, {@code walk},
 * {@code walkCurrentNode}, and {@code search}).
 *
 * <p>Each {@code AbstractPathJob} instance executes single-threaded on one Citadel pathfinding
 * worker ({@code call() -> search()}). Scratch {@link BlockPos.MutableBlockPos} fields are
 * partitioned strictly by call-stack depth so nested calls never alias, and immutable
 * {@code new BlockPos(x, y, z)} instances are always constructed whenever retained by {@link MNode}.
 */
@Pseudo
@Mixin(value = AbstractPathJob.class, remap = false)
public abstract class CitadelPathJobAllocMixin {
    @Shadow(remap = false) @Final protected BlockPos start;
    @Shadow(remap = false) @Final protected LevelReader world;
    @Shadow(remap = false) @Final private Queue<MNode> nodesOpen;
    @Shadow(remap = false) @Final private Map<Integer, MNode> nodesVisited;
    @Shadow(remap = false) IPassabilityNavigator passabilityNavigator;
    @Shadow(remap = false) private boolean allowJumpPointSearchTypeWalk;
    @Shadow(remap = false) private int entitySizeXZStart;
    @Shadow(remap = false) private int entitySizeXZEnd;
    @Shadow(remap = false) private int entitySizeY;
    @Shadow(remap = false) private PathingOptions pathingOptions;
    @Shadow(remap = false) private double maxJumpHeight;
    @Shadow(remap = false) private int maxNavigableGroundDist;

    @Shadow(remap = false)
    private static boolean nodeClosed(MNode node) {
        throw new AssertionError();
    }

    @Shadow(remap = false) protected abstract boolean onLadderGoingUp(MNode currentNode, BlockPos dPos);
    @Shadow(remap = false) private Pair<Integer, BlockPos> getHighest(MNode node) {
        throw new AssertionError();
    }
    @Shadow(remap = false) public abstract boolean isLiquid(BlockState state);
    @Shadow(remap = false) protected abstract double computeHeuristic(BlockPos pos);
    @Shadow(remap = false) protected abstract double computeCost(
            BlockPos dPos, boolean isSwimming, boolean onPath, boolean onRails,
            boolean railsExit, boolean swimStart, boolean corner, BlockState state, BlockPos pos);
    @Shadow(remap = false) private void performJumpPointSearch(MNode parent, BlockPos dPos, MNode node) {
        throw new AssertionError();
    }
    @Shadow(remap = false) private MNode createNode(
            MNode parent, BlockPos pos, int nodeKey, boolean isSwimming,
            double heuristic, double cost, double score) {
        throw new AssertionError();
    }
    @Shadow(remap = false) private boolean updateCurrentNode(
            MNode parent, MNode node, double heuristic, double cost, double score) {
        throw new AssertionError();
    }
    @Shadow(remap = false) private double getStartY(VoxelShape bb, int def) {
        throw new AssertionError();
    }
    @Shadow(remap = false) private double getEndY(VoxelShape bb, int def) {
        throw new AssertionError();
    }
    @Shadow(remap = false) protected abstract SurfaceType isFlyable(BlockState block, BlockPos pos, MNode parent);
    @Shadow(remap = false) protected abstract SurfaceType isWalkableSurface(BlockState blockState, BlockPos pos);
    @Shadow(remap = false) protected abstract boolean isLadder(Block block, BlockPos pos);
    @Shadow(remap = false) protected abstract boolean isLadder(BlockPos pos);

    // Depth-isolated per-job scratch positions (never shared across active frames on the same stack):
    // Depth 2: isPassableBB / isPassableBBDown / isPassableBBFull
    @Unique private final BlockPos.MutableBlockPos stannum$scratchBB = new BlockPos.MutableBlockPos();
    // Depth 3A: checkHeadBlock
    @Unique private final BlockPos.MutableBlockPos stannum$scratchHead = new BlockPos.MutableBlockPos();
    // Depth 3B: handleTargetNotPassable
    @Unique private final BlockPos.MutableBlockPos stannum$scratchTarget = new BlockPos.MutableBlockPos();
    // Depth 4: getGroundHeight / handleNotStanding / checkDrop / handleInLiquid
    @Unique private final BlockPos.MutableBlockPos stannum$scratchGround = new BlockPos.MutableBlockPos();
    // Depth 5: walk
    @Unique private final BlockPos.MutableBlockPos stannum$scratchWalkPos = new BlockPos.MutableBlockPos();
    @Unique private final BlockPos.MutableBlockPos stannum$scratchWalkAux = new BlockPos.MutableBlockPos();
    @Unique private final BlockPos.MutableBlockPos stannum$scratchWalkDPos = new BlockPos.MutableBlockPos();
    // Depth 6: search / walkCurrentNode / onLadderGoingDown
    @Unique private final BlockPos.MutableBlockPos stannum$scratchNodeBelow = new BlockPos.MutableBlockPos();
    @Unique private final BlockPos.MutableBlockPos stannum$scratchCurrentDPos = new BlockPos.MutableBlockPos();

    @Redirect(
            method = "search()Lnet/minecraft/world/level/pathfinder/Path;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/core/BlockPos;below()Lnet/minecraft/core/BlockPos;"))
    private BlockPos stannum$searchBelow(BlockPos pos) {
        return this.stannum$scratchNodeBelow.set(
                pos.getX(), pos.getY() - 1, pos.getZ());
    }

    /**
     * @author Stannum
     * @reason Compute horizontal Direction from integer coordinate delta without allocating BlockPos.
     */
    @Overwrite(remap = false)
    public static Direction getXZFacing(BlockPos pos, BlockPos neighbor) {
        return CitadelPathfindingCompat.getXZFacing(pos, neighbor);
    }

    /**
     * @author Stannum
     * @reason Reuse job-local scratch coordinates in walkCurrentNode instead of subtract()/below().
     */
    @Overwrite(remap = false)
    private void walkCurrentNode(MNode node) {
        BlockPos nodePos = node.pos;
        int nx = nodePos.getX();
        int ny = nodePos.getY();
        int nz = nodePos.getZ();

        BlockPos dPos = PathfindingConstants.BLOCKPOS_IDENTITY;
        int dx = 0;
        int dy = 0;
        int dz = 0;
        if (node.parent != null) {
            BlockPos pPos = node.parent.pos;
            dx = nx - pPos.getX();
            dy = ny - pPos.getY();
            dz = nz - pPos.getZ();
            dPos = this.stannum$scratchCurrentDPos.set(dx, dy, dz);
        }

        if (this.onLadderGoingUp(node, dPos)) {
            this.walk(node, PathfindingConstants.BLOCKPOS_UP);
        }
        if (this.onLadderGoingDown(node, dPos)) {
            this.walk(node, PathfindingConstants.BLOCKPOS_DOWN);
        }
        if (this.pathingOptions.canClimb()) {
            if (this.getHighest(node).getFirst() > 1) {
                this.walk(node, PathfindingConstants.BLOCKPOS_IDENTITY.above(this.getHighest(node).getFirst()));
            }
            if (node.parent != null && dx == 0 && dz == 0 && dy > 1) {
                if (this.getHighest(node.parent).getSecond() != null) {
                    this.walk(node, this.getHighest(node.parent).getSecond());
                }
            }
        }
        if ((node.parent == null || !(node.parent.pos.getX() == nx
                && node.parent.pos.getY() == ny - 1
                && node.parent.pos.getZ() == nz))
                && node.isCornerNode()) {
            this.walk(node, PathfindingConstants.BLOCKPOS_DOWN);
            return;
        }
        this.stannum$scratchNodeBelow.set(nx, ny - 1, nz);
        if (this.isPassable(this.stannum$scratchNodeBelow, node.parent)
                && !node.isSwimming()
                && this.isLiquid(this.world.getBlockState(
                        this.stannum$scratchNodeBelow.set(nx, ny - 1, nz)))) {
            this.walk(node, PathfindingConstants.BLOCKPOS_DOWN);
        }
        if (dz <= 0) {
            this.walk(node, PathfindingConstants.BLOCKPOS_NORTH);
        }
        if (dx >= 0) {
            this.walk(node, PathfindingConstants.BLOCKPOS_EAST);
        }
        if (dz >= 0) {
            this.walk(node, PathfindingConstants.BLOCKPOS_SOUTH);
        }
        if (dx <= 0) {
            this.walk(node, PathfindingConstants.BLOCKPOS_WEST);
        }
    }

    /**
     * @author Stannum
     * @reason Reuse scratchNodeBelow instead of allocating currentNode.pos.below() on every node expansion.
     */
    @Overwrite(remap = false)
    private boolean onLadderGoingDown(MNode currentNode, BlockPos dPos) {
        if (dPos.getY() <= 0 || dPos.getX() != 0 || dPos.getZ() != 0) {
            BlockPos p = currentNode.pos;
            return this.isLadder(this.stannum$scratchNodeBelow.set(
                    p.getX(), p.getY() - 1, p.getZ()));
        }
        return false;
    }

    /**
     * @author Stannum
     * @reason Perform ground-height probe, closed-node lookup, and swim/cost checks in int + scratchWalkPos,
     *         allocating an immutable BlockPos exclusively when instantiating a brand-new MNode.
     */
    @Overwrite(remap = false)
    protected final boolean walk(MNode parent, BlockPos dPos) {
        int dx = dPos.getX();
        int dy = dPos.getY();
        int dz = dPos.getZ();
        boolean dPosModified = false;

        BlockPos parentPos = parent.pos;
        int ppx = parentPos.getX();
        int ppy = parentPos.getY();
        int ppz = parentPos.getZ();

        int px = ppx + dx;
        int py = ppy + dy;
        int pz = ppz + dz;

        this.stannum$scratchWalkPos.set(px, py, pz);
        int newY = this.getGroundHeight(parent, this.stannum$scratchWalkPos);
        if (newY < this.world.getMinBuildHeight()) {
            return false;
        }

        boolean corner = false;
        if (py != newY) {
            if (!parent.isCornerNode() && newY - py > 0
                    && (parent.parent == null || !(parent.parent.pos.getX() == ppx
                    && parent.parent.pos.getY() == ppy + (newY - py)
                    && parent.parent.pos.getZ() == ppz))) {
                dx = 0;
                dy = newY - py;
                dz = 0;
                dPosModified = true;
                px = ppx;
                py = ppy + dy;
                pz = ppz;
                corner = true;
            } else if (!parent.isCornerNode() && newY - py < 0 && (dx != 0 || dz != 0)
                    && (parent.parent == null || !(ppx == parent.parent.pos.getX()
                    && ppy - 1 == parent.parent.pos.getY()
                    && ppz == parent.parent.pos.getZ()))) {
                dy = 0;
                dPosModified = true;
                px = ppx + dx;
                py = ppy;
                pz = ppz + dz;
                corner = true;
            } else if (!this.pathingOptions.canClimb() || dy <= 1) {
                dy += newY - py;
                dPosModified = true;
                py = newY;
            }
        }

        int nodeKey = CitadelPathfindingCompat.computeNodeKey(px, py, pz);
        MNode node = this.nodesVisited.get(nodeKey);
        if (nodeClosed(node)) {
            return false;
        }

        boolean isSwimming = node == null
                ? SurfaceType.isWater(this.world, this.stannum$scratchWalkAux.set(px, py - 1, pz))
                : node.isSwimming();
        if (isSwimming && !this.pathingOptions.canSwim()) {
            return false;
        }

        boolean swimStart = isSwimming && !parent.isSwimming();
        this.stannum$scratchWalkPos.set(px, py, pz);
        BlockState state = this.world.getBlockState(this.stannum$scratchWalkPos);
        boolean onRoad = false;
        boolean onRails = this.pathingOptions.canUseRails()
                && this.world.getBlockState(corner
                        ? this.stannum$scratchWalkAux.set(px, py - 1, pz)
                        : this.stannum$scratchWalkPos).getBlock() instanceof BaseRailBlock;
        boolean railsExit = !onRails && parent != null && parent.isOnRails();

        BlockPos effectiveDPos = dPosModified ? this.stannum$scratchWalkDPos.set(dx, dy, dz) : dPos;
        double stepCost = this.computeCost(
                effectiveDPos, isSwimming, onRoad, onRails, railsExit, swimStart, corner, state,
                this.stannum$scratchWalkPos);
        double heuristic = this.computeHeuristic(this.stannum$scratchWalkPos);
        double cost = parent.getCost() + stepCost;
        double score = cost + heuristic;

        if (node == null) {
            node = this.createNode(parent, new BlockPos(px, py, pz), nodeKey, isSwimming, heuristic, cost, score);
            node.setOnRails(onRails);
            node.setCornerNode(corner);
        } else if (this.updateCurrentNode(parent, node, heuristic, cost, score)) {
            return false;
        }

        this.nodesOpen.offer(node);
        if (this.pathingOptions.canClimb() && dy > 1) {
            return true;
        }
        BlockPos jpsDPos = (this.allowJumpPointSearchTypeWalk && dPosModified)
                ? new BlockPos(dx, dy, dz)
                : effectiveDPos;
        this.performJumpPointSearch(parent, jpsDPos, node);
        return true;
    }

    /**
     * @author Stannum
     * @reason Reuse depth-isolated scratchGround for vertical ground scanning instead of pos.above()/below(i).
     */
    @Overwrite(remap = false)
    protected int getGroundHeight(MNode parent, BlockPos pos) {
        int px = pos.getX();
        int py = pos.getY();
        int pz = pos.getZ();

        if (this.checkHeadBlock(parent, pos)) {
            BlockPos.MutableBlockPos above = this.stannum$scratchGround.set(px, py + 1, pz);
            return this.handleTargetNotPassable(parent, above, this.world.getBlockState(above));
        }

        BlockState target = this.world.getBlockState(pos);
        if (parent != null && !this.isPassableBB(parent.pos, pos, parent)) {
            return this.handleTargetNotPassable(parent, pos, target);
        }

        int i = 0;
        BlockState below = null;
        SurfaceType lastSurfaceType = null;
        BlockPos.MutableBlockPos scratch = this.stannum$scratchGround;
        while (i < this.maxNavigableGroundDist) {
            i++;
            below = this.world.getBlockState(scratch.set(px, py - i, pz));
            if (this.pathingOptions.isFlying()) {
                lastSurfaceType = this.isFlyable(below, pos, parent);
                if (lastSurfaceType == SurfaceType.FLYABLE) {
                    return py;
                }
            } else {
                lastSurfaceType = this.isWalkableSurface(below, pos);
                if (lastSurfaceType == SurfaceType.WALKABLE) {
                    return py;
                }
            }
        }

        return lastSurfaceType != SurfaceType.NOT_PASSABLE && below != null
                ? this.handleNotStanding(parent, pos, below)
                : -1;
    }

    /**
     * @author Stannum
     * @reason Reuse scratchGround instead of pos.below() in handleNotStanding.
     */
    @Overwrite(remap = false)
    private int handleNotStanding(MNode parent, BlockPos pos, BlockState below) {
        boolean isSwimming = parent != null && parent.isSwimming();
        if (this.isLiquid(below)) {
            return this.handleInLiquid(pos, below, isSwimming);
        }
        if (this.isLadder(below.getBlock(), this.stannum$scratchGround.set(
                pos.getX(), pos.getY() - 1, pos.getZ()))) {
            return pos.getY();
        }
        return this.checkDrop(parent, pos, isSwimming);
    }

    /**
     * @author Stannum
     * @reason Reuse scratchGround instead of parent.pos.below() and pos.below(i) in checkDrop.
     */
    @SuppressWarnings("deprecation")
    @Overwrite(remap = false)
    private int checkDrop(MNode parent, BlockPos pos, boolean isSwimming) {
        boolean canDrop = parent != null && !parent.isLadder();
        boolean isChonker = true;
        if (this.pathingOptions.canClimb() && parent != null && pos.getY() > parent.pos.getY() + 1) {
            return pos.getY();
        }
        BlockPos.MutableBlockPos scratch = this.stannum$scratchGround;
        if (!isChonker) {
            if (!canDrop || isSwimming) {
                return -1;
            }
            BlockPos pPos = parent.pos;
            if (pPos.getX() != pos.getX() || pPos.getZ() != pos.getZ()) {
                scratch.set(pPos.getX(), pPos.getY() - 1, pPos.getZ());
                if (this.isPassableBBFull(scratch, parent)
                        && this.isWalkableSurface(this.world.getBlockState(scratch), scratch) == SurfaceType.DROPABLE) {
                    return -1;
                }
            }
        }
        int px = pos.getX();
        int py = pos.getY();
        int pz = pos.getZ();
        for (int i = 2; i <= 10; i++) {
            BlockState below = this.world.getBlockState(scratch.set(px, py - i, pz));
            if (this.isWalkableSurface(below, pos) == SurfaceType.WALKABLE && i <= 4 || below.liquid()) {
                return py - i + 1;
            }
            if (below.isAir()) {
                return -1;
            }
        }
        return -1;
    }

    /**
     * @author Stannum
     * @reason Reuse scratchGround instead of pos.below() in handleInLiquid.
     */
    @Overwrite(remap = false)
    private int handleInLiquid(BlockPos pos, BlockState below, boolean isSwimming) {
        if (isSwimming) {
            return pos.getY();
        }
        if (this.pathingOptions.canSwim()
                && SurfaceType.isWater(this.world, this.stannum$scratchGround.set(
                        pos.getX(), pos.getY() - 1, pos.getZ()))) {
            return pos.getY();
        }
        return -1;
    }

    /**
     * @author Stannum
     * @reason Reuse depth-isolated scratchTarget instead of 11 pos.above(2)/parent.pos.below() allocations.
     */
    @Overwrite(remap = false)
    private int handleTargetNotPassable(MNode parent, BlockPos pos, BlockState targetBlock) {
        boolean canJump = parent != null && !parent.isLadder() && !parent.isSwimming();
        if (!canJump || SurfaceType.getSurfaceType(this.world, targetBlock, pos) != SurfaceType.WALKABLE) {
            return -1;
        }

        int px = pos.getX();
        int py = pos.getY();
        int pz = pos.getZ();
        BlockPos.MutableBlockPos scratch = this.stannum$scratchTarget;

        scratch.set(px, py + 2, pz);
        if (!this.isPassable(scratch, parent)) {
            VoxelShape bb1 = this.world.getBlockState(pos).getBlockSupportShape(this.world, pos);
            scratch.set(px, py + 2, pz);
            VoxelShape bb2 = this.world.getBlockState(scratch).getBlockSupportShape(this.world, scratch);
            if ((double) (py + 2) + this.getStartY(bb2, 1) - ((double) py + this.getEndY(bb1, 0)) < 2.0D) {
                return -1;
            }
        }

        BlockPos parentPos = parent.pos;
        int ppx = parentPos.getX();
        int ppy = parentPos.getY();
        int ppz = parentPos.getZ();
        scratch.set(ppx, ppy + 2, ppz);
        if (!this.isPassable(scratch, parent)) {
            VoxelShape bb1 = this.world.getBlockState(pos).getBlockSupportShape(this.world, pos);
            scratch.set(ppx, ppy + 2, ppz);
            VoxelShape bb2 = this.world.getBlockState(scratch).getBlockSupportShape(this.world, scratch);
            if ((double) (ppy + 2) + this.getStartY(bb2, 1) - ((double) py + this.getEndY(bb1, 0)) < 2.0D) {
                return -1;
            }
        }

        scratch.set(ppx, ppy - 1, ppz);
        BlockState belowState = this.world.getBlockState(scratch);
        VoxelShape bb1 = belowState.getBlockSupportShape(this.world, scratch);
        double y = bb1.max(Direction.Axis.Y);
        double dy = y + (double) (ppy - 1);
        double targetY = targetBlock.getBlockSupportShape(this.world, pos).max(Direction.Axis.Y) + (double) py;
        if (targetY - dy < this.maxJumpHeight) {
            return py + 1;
        }
        if (targetBlock.getBlock() instanceof StairBlock
                && y - 0.5D < this.maxJumpHeight
                && targetBlock.getValue(StairBlock.HALF) == Half.BOTTOM
                && getXZFacing(parentPos, pos) == targetBlock.getValue(StairBlock.FACING)) {
            return py + 1;
        }
        return -1;
    }

    /**
     * @author Stannum
     * @reason Reuse depth-isolated scratchHead instead of repeated pos.above()/below() allocations.
     */
    @Overwrite(remap = false)
    private boolean checkHeadBlock(MNode parent, BlockPos pos) {
        int px = pos.getX();
        int py = pos.getY();
        int pz = pos.getZ();
        int localY = py;

        VoxelShape bb = this.world.getBlockState(pos).getCollisionShape(this.world, pos);
        if (bb.max(Direction.Axis.Y) < 1.0D) {
            localY = py + 1;
        }

        BlockPos.MutableBlockPos scratch = this.stannum$scratchHead;
        if (parent == null || !this.isPassableBB(parent.pos, scratch.set(px, py + 1, pz), parent)) {
            scratch.set(px, py - 1, pz);
            VoxelShape bb1 = this.world.getBlockState(scratch).getBlockSupportShape(this.world, scratch);
            scratch.set(px, py + 1, pz);
            VoxelShape bb2 = this.world.getBlockState(scratch).getBlockSupportShape(this.world, scratch);
            if ((double) (py + 1) + this.getStartY(bb2, 1) - ((double) (py - 1) + this.getEndY(bb1, 0)) < 2.0D) {
                return true;
            }
            if (parent != null) {
                BlockPos pPos = parent.pos;
                BlockState parentBelowState = this.world.getBlockState(
                        scratch.set(pPos.getX(), pPos.getY() - 1, pPos.getZ()));
                VoxelShape bb3 = parentBelowState.getBlockSupportShape(this.world, scratch.set(px, py - 1, pz));
                if ((double) (py + 1) + this.getStartY(bb2, 1)
                        - ((double) (pPos.getY() - 1) + this.getEndY(bb3, 0)) < 1.75D) {
                    return true;
                }
            }
        }

        if (parent != null) {
            BlockState hereState = this.world.getBlockState(scratch.set(px, localY - 1, pz));
            VoxelShape bb1 = this.world.getBlockState(pos).getBlockSupportShape(this.world, pos);
            scratch.set(px, localY + 1, pz);
            VoxelShape bb2 = this.world.getBlockState(scratch).getBlockSupportShape(this.world, scratch);
            if ((double) (localY + 1) + this.getStartY(bb2, 1) - ((double) py + this.getEndY(bb1, 0)) >= 2.0D) {
                return false;
            }
            return this.isLiquid(hereState) && !this.isPassable(pos, parent);
        }
        return false;
    }

    /**
     * @author Stannum
     * @reason Avoid TrapDoorBlock BlockPos#subtract allocations in isPassable.
     */
    @SuppressWarnings("deprecation")
    @Overwrite(remap = false)
    protected boolean isPassable(BlockState block, BlockPos pos, MNode parent) {
        BlockPos parentPos = parent == null ? this.start : parent.pos;
        BlockState parentState = this.world.getBlockState(parentPos);
        if (parentState.getBlock() instanceof TrapDoorBlock) {
            int dx = pos.getX() - parentPos.getX();
            int dz = pos.getZ() - parentPos.getZ();
            if (dx != 0 || dz != 0) {
                Direction dir = getXZFacing(parentPos, pos);
                Direction facing = parentState.getValue(TrapDoorBlock.FACING);
                if (dir == facing.getOpposite()) {
                    return false;
                }
            }
        }
        if (!block.isAir()) {
            VoxelShape shape = block.getBlockSupportShape(this.world, pos);
            if (block.blocksMotion() && !shape.isEmpty() && shape.max(Direction.Axis.Y) > 0.1D) {
                if (block.getBlock() instanceof TrapDoorBlock) {
                    int dx = pos.getX() - parentPos.getX();
                    int dy = pos.getY() - parentPos.getY();
                    int dz = pos.getZ() - parentPos.getZ();
                    if (dy != 0 && dx == 0 && dz == 0) {
                        return true;
                    }
                    Direction dir = getXZFacing(parentPos, pos);
                    Direction facing = block.getValue(TrapDoorBlock.FACING);
                    if (dir == facing.getOpposite()) {
                        return true;
                    }
                    return dir != facing;
                }
                return this.pathingOptions.canEnterDoors() && (block.getBlock() instanceof DoorBlock
                        || block.getBlock() instanceof FenceGateBlock)
                        || block.getBlock() instanceof PressurePlateBlock
                        || block.getBlock() instanceof SignBlock
                        || block.getBlock() instanceof AbstractBannerBlock;
            }
            if (block.getBlock() instanceof FireBlock || block.getBlock() instanceof SweetBerryBushBlock) {
                return false;
            }
            if (this.isLadder(block.getBlock(), pos)) {
                return true;
            }
            if (shape.isEmpty() || shape.max(Direction.Axis.Y) <= 0.125D
                    && !this.isLiquid(block)
                    && (block.getBlock() != Blocks.SNOW || block.getValue(SnowLayerBlock.LAYERS) == 1)) {
                PathType pathType = block.getBlockPathType(this.world, pos, null);
                return pathType == null;
            }
            return false;
        }
        return true;
    }

    /**
     * @author Stannum
     * @reason Defensively convert MutableBlockPos to immutable only if a custom IPassabilityNavigator is present.
     */
    @Overwrite(remap = false)
    protected boolean isPassable(BlockPos pos, MNode parent) {
        BlockState state = this.world.getBlockState(pos);
        VoxelShape shape = state.getBlockSupportShape(this.world, pos);
        if (this.passabilityNavigator != null) {
            BlockPos navPos = pos instanceof BlockPos.MutableBlockPos ? pos.immutable() : pos;
            if (this.passabilityNavigator.isBlockExplicitlyNotPassable(state, navPos, navPos)) {
                return false;
            }
            if (shape.isEmpty() || shape.max(Direction.Axis.Y) <= 0.1D) {
                if (this.passabilityNavigator.isBlockExplicitlyPassable(state, navPos, navPos)) {
                    return this.isPassable(state, pos, parent);
                }
                return true;
            }
            return this.isPassable(state, pos, parent);
        }
        if (shape.isEmpty() || shape.max(Direction.Axis.Y) <= 0.1D) {
            return true;
        }
        return this.isPassable(state, pos, parent);
    }

    /**
     * @author Stannum
     * @reason Reuse depth-isolated scratchBB instead of allocating BlockPos#offset per bounding-box cell.
     */
    @Overwrite(remap = false)
    protected boolean isPassableBBFull(BlockPos pos, MNode parent) {
        int baseX = pos.getX();
        int baseY = pos.getY();
        int baseZ = pos.getZ();
        BlockPos.MutableBlockPos scratch = this.stannum$scratchBB;
        for (int x = this.entitySizeXZStart; x <= this.entitySizeXZEnd; x++) {
            for (int y = 0; y < this.entitySizeY; y++) {
                for (int z = this.entitySizeXZStart; z <= this.entitySizeXZEnd; z++) {
                    scratch.set(baseX + x, baseY + y, baseZ + z);
                    if (!this.isPassable(scratch, parent)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /**
     * @author Stannum
     * @reason Reuse depth-isolated scratchBB instead of allocating two BlockPos instances per (i, y) step.
     */
    @Overwrite(remap = false)
    protected boolean isPassableBB(BlockPos parentPos, BlockPos pos, MNode parent) {
        Direction facingDir = getXZFacing(parentPos, pos);
        if (facingDir == Direction.DOWN || facingDir == Direction.UP) {
            return false;
        }
        facingDir = facingDir.getClockWise();
        int baseX = pos.getX();
        int baseY = pos.getY();
        int baseZ = pos.getZ();
        int stepX = facingDir.getStepX();
        int stepY = facingDir.getStepY();
        int stepZ = facingDir.getStepZ();
        BlockPos.MutableBlockPos scratch = this.stannum$scratchBB;
        for (int i = this.entitySizeXZStart; i <= this.entitySizeXZEnd; i++) {
            int ox = baseX + stepX * i;
            int oyBase = baseY + stepY * i;
            int oz = baseZ + stepZ * i;
            for (int y = 0; y < this.entitySizeY; y++) {
                scratch.set(ox, oyBase + y, oz);
                if (!this.isPassable(scratch, parent)) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * @author Stannum
     * @reason Reuse depth-isolated scratchBB instead of allocating two BlockPos instances per (i, y) step.
     */
    @Overwrite(remap = false)
    protected boolean isPassableBBDown(BlockPos parentPos, BlockPos pos, MNode parent) {
        Direction facingDir = getXZFacing(parentPos, pos);
        if (facingDir == Direction.DOWN || facingDir == Direction.UP) {
            return false;
        }
        facingDir = facingDir.getClockWise();
        int baseX = pos.getX();
        int baseY = pos.getY();
        int baseZ = pos.getZ();
        int parentY = parentPos.getY();
        int stepX = facingDir.getStepX();
        int stepY = facingDir.getStepY();
        int stepZ = facingDir.getStepZ();
        BlockPos.MutableBlockPos scratch = this.stannum$scratchBB;
        for (int i = this.entitySizeXZStart; i <= this.entitySizeXZEnd; i++) {
            int ox = baseX + stepX * i;
            int oyBase = baseY + stepY * i;
            int oz = baseZ + stepZ * i;
            for (int y = 0; y < this.entitySizeY; y++) {
                scratch.set(ox, oyBase + y, oz);
                if (!this.isPassable(scratch, parent) || baseY <= parentY) {
                    return false;
                }
            }
        }
        return true;
    }
}
