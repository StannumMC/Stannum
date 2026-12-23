package io.github.stannummc.stannum.compat.embeddium;

import net.minecraft.client.renderer.chunk.VisGraph;
import net.minecraft.client.renderer.chunk.VisibilitySet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Method;
import java.util.BitSet;

/**
 * Zero-allocation worker-thread helpers for Embeddium chunk meshing ({@code ChunkBuilderMeshingTask},
 * {@code FluidRenderer}, and {@code VisGraph}).
 *
 * <p>Controlled by {@code -Dstannum.chunkMeshingZeroCir=false}.
 */
public final class ChunkMeshingFastCompat {
    public static final String PROPERTY = "stannum.chunkMeshingZeroCir";
    public static final boolean ENABLED = Boolean.parseBoolean(System.getProperty(PROPERTY, "true"));

    /** Implemented on {@link VisGraph} via {@code VisGraphZeroAllocMixin} for per-worker reuse. */
    public interface VisGraphResettable {
        void stannum$resetVisGraph();
    }

    // Exact Direction.Plane.HORIZONTAL offsets (NORTH, EAST, SOUTH, WEST) without Direction.<clinit> or ArrayItr.
    private static final int[] HORIZONTAL_DX = {0, 1, 0, -1};
    private static final int[] HORIZONTAL_DZ = {-1, 0, 1, 0};

    // Lazy holder so touching ChunkMeshingFastCompat never triggers Direction.<clinit> during Mixin postApply.
    private static final class DirectionHolder {
        // Bit order: 0=WEST, 1=EAST, 2=DOWN, 3=UP, 4=NORTH, 5=SOUTH
        static final Direction[] FACES = {
                Direction.WEST, Direction.EAST, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH
        };
    }

    // Separate worker-thread scratch MutableBlockPos instances so nested FluidRenderer calls never alias.
    private static final ThreadLocal<BlockPos.MutableBlockPos> RENDER_SCRATCH_POS =
            ThreadLocal.withInitial(BlockPos.MutableBlockPos::new);
    private static final ThreadLocal<BlockPos.MutableBlockPos> ABOVE_SCRATCH_POS =
            ThreadLocal.withInitial(BlockPos.MutableBlockPos::new);
    private static final ThreadLocal<BlockPos.MutableBlockPos> FLOW_SCRATCH_POS =
            ThreadLocal.withInitial(BlockPos.MutableBlockPos::new);
    private static final ThreadLocal<BlockPos.MutableBlockPos> BACKWARD_UP_SCRATCH_POS =
            ThreadLocal.withInitial(BlockPos.MutableBlockPos::new);

    // Worker-thread reusable VisGraph (eliminates BitSet(4096) alloc per chunk) & fixed int[4096] BFS queue.
    private static final ThreadLocal<VisGraph> VIS_GRAPH_LOCAL = ThreadLocal.withInitial(VisGraph::new);
    private static final ThreadLocal<int[]> VIS_QUEUE_LOCAL = ThreadLocal.withInitial(() -> new int[4096]);

    private static final ClassValue<Boolean> STANDARD_FLOWING_FLUID = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            if (!FlowingFluid.class.isAssignableFrom(type)) {
                return Boolean.FALSE;
            }
            try {
                Method m = type.getMethod("m_7000_", BlockGetter.class, BlockPos.class, FluidState.class);
                return m.getDeclaringClass() == FlowingFluid.class;
            } catch (Throwable ignored) {
                return Boolean.FALSE;
            }
        }
    };

    private ChunkMeshingFastCompat() {}

    /**
     * Reusable per-worker {@link BlockPos.MutableBlockPos} replacing {@code new BlockPos.MutableBlockPos()}
     * inside {@code FluidRenderer.render}.
     */
    public static BlockPos.MutableBlockPos borrowFluidScratchPos() {
        return RENDER_SCRATCH_POS.get().m_122178_(0, 0, 0);
    }

    /**
     * Zero-allocation replacement for {@code world.getFluidState(blockPos.above())} in
     * {@code FluidRenderer.fluidHeight}.
     */
    public static FluidState getFluidStateAbove(BlockAndTintGetter world, BlockPos pos) {
        BlockPos.MutableBlockPos scratch = ABOVE_SCRATCH_POS.get();
        scratch.m_122178_(pos.m_123341_(), pos.m_123342_() + 1, pos.m_123343_());
        return world.m_6425_(scratch);
    }

    /**
     * Zero-allocation replacement for {@code fluidState.shouldRenderBackwardUpFace(world, pos)}
     * ({@code FluidState.m_76171_}) at {@code FluidRenderer.render:311} (eliminates 9 {@code BlockPos.offset}
     * allocations per water top face = 16.6%–28.4% of remaining Chunk allocations).
     */
    public static boolean shouldRenderBackwardUpFace(FluidState self, BlockGetter level, BlockPos pos) {
        Fluid selfFluid = self.m_76152_();
        int bx = pos.m_123341_();
        int by = pos.m_123342_();
        int bz = pos.m_123343_();
        BlockPos.MutableBlockPos cursor = BACKWARD_UP_SCRATCH_POS.get();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                cursor.m_122178_(bx + dx, by, bz + dz);
                if (!level.m_6425_(cursor).m_76152_().m_6212_(selfFluid)
                        && !level.m_8055_(cursor).m_60804_(level, cursor)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Zero-allocation fast path for {@code fluidState.getFlow(world, pos)} ({@code FluidState.m_76179_})
     * used by {@code FluidRenderer.render}.
     */
    public static Vec3 getFluidFlow(FluidState fluidState, BlockGetter world, BlockPos pos) {
        Fluid fluid = fluidState.m_76152_();
        if (!STANDARD_FLOWING_FLUID.get(fluid.getClass())) {
            return fluidState.m_76179_(world, pos);
        }
        if (Boolean.TRUE.equals(fluidState.m_61143_(FlowingFluid.f_75947_))) {
            return fluidState.m_76179_(world, pos);
        }

        double flowX = 0.0D;
        double flowZ = 0.0D;
        int bx = pos.m_123341_();
        int by = pos.m_123342_();
        int bz = pos.m_123343_();
        float selfHeight = fluidState.m_76182_();
        BlockPos.MutableBlockPos cursor = FLOW_SCRATCH_POS.get();

        for (int i = 0; i < 4; i++) {
            int dx = HORIZONTAL_DX[i];
            int dz = HORIZONTAL_DZ[i];
            cursor.m_122178_(bx + dx, by, bz + dz);
            FluidState neighbor = world.m_6425_(cursor);
            if (!affectsFlow(fluid, neighbor)) {
                continue;
            }
            float neighborHeight = neighbor.m_76182_();
            float delta = 0.0F;
            if (neighborHeight == 0.0F) {
                if (!world.m_8055_(cursor).m_280555_()) {
                    cursor.m_122178_(bx + dx, by - 1, bz + dz);
                    FluidState belowNeighbor = world.m_6425_(cursor);
                    if (affectsFlow(fluid, belowNeighbor)) {
                        neighborHeight = belowNeighbor.m_76182_();
                        if (neighborHeight > 0.0F) {
                            delta = selfHeight - (neighborHeight - 0.8888889F);
                        }
                    }
                }
            } else if (neighborHeight > 0.0F) {
                delta = selfHeight - neighborHeight;
            }
            if (delta != 0.0F) {
                flowX += (float) dx * delta;
                flowZ += (float) dz * delta;
            }
        }

        if (flowX == 0.0D && flowZ == 0.0D) {
            return Vec3.f_82478_;
        }
        double len = Math.sqrt(flowX * flowX + flowZ * flowZ);
        return len < 1.0E-4D ? Vec3.f_82478_ : new Vec3(flowX / len, 0.0D, flowZ / len);
    }

    /**
     * Reusable worker-thread {@link VisGraph} replacing {@code new VisGraph()} inside
     * {@code ChunkBuilderMeshingTask.execute}, eliminating per-chunk {@code BitSet(4096)} allocations.
     */
    public static VisGraph borrowVisGraph() {
        VisGraph cached = VIS_GRAPH_LOCAL.get();
        if ((Object) cached instanceof VisGraphResettable resettable) {
            resettable.stannum$resetVisGraph();
            return cached;
        }
        return new VisGraph();
    }

    /**
     * Zero-allocation replacement for {@link VisGraph#m_112958_()} ({@code resolve()}).
     * Uses a per-worker fixed {@code int[4096]} linear BFS queue and 6-bit face bitmask,
     * eliminating all {@code IntArrayFIFOQueue}, {@code int[]} resize/shrink, and {@code EnumSet} allocations.
     */
    public static VisibilitySet resolveVisGraph(BitSet bitSet, int empty, int[] indexOfEdges) {
        VisibilitySet visibilitySet = new VisibilitySet();
        if (4096 - empty < 256) {
            visibilitySet.m_112992_(true);
            return visibilitySet;
        }
        if (empty == 0) {
            visibilitySet.m_112992_(false);
            return visibilitySet;
        }
        int[] queue = VIS_QUEUE_LOCAL.get();
        Direction[] faces = DirectionHolder.FACES;
        for (int start : indexOfEdges) {
            if (bitSet.get(start)) {
                continue;
            }
            int mask = floodFillMask(bitSet, queue, start);
            if (mask != 0) {
                for (int i = 0; i < 6; i++) {
                    if ((mask & (1 << i)) == 0) {
                        continue;
                    }
                    Direction d1 = faces[i];
                    for (int j = 0; j < 6; j++) {
                        if ((mask & (1 << j)) != 0) {
                            visibilitySet.m_112986_(d1, faces[j], true);
                        }
                    }
                }
            }
        }
        return visibilitySet;
    }

    /**
     * Linear-array BFS over the 16x16x16 section matching {@code VisGraph.m_112959_(int)} bit-for-bit.
     * Index encoding (exact vanilla {@code VisGraph.m_112961_}): {@code x | (z << 4) | (y << 8)}.
     * Face bits: 0=WEST(x=0), 1=EAST(x=15), 2=DOWN(y=0), 3=UP(y=15), 4=NORTH(z=0), 5=SOUTH(z=15).
     */
    private static int floodFillMask(BitSet bitSet, int[] queue, int start) {
        int head = 0;
        int tail = 0;
        bitSet.set(start, true);
        queue[tail++] = start;
        int mask = 0;

        while (head < tail) {
            int idx = queue[head++];
            int x = idx & 15;
            if (x == 0) {
                mask |= 1; // WEST
            } else {
                int n = idx - 1;
                if (!bitSet.get(n)) {
                    bitSet.set(n, true);
                    queue[tail++] = n;
                }
            }
            if (x == 15) {
                mask |= 2; // EAST
            } else {
                int n = idx + 1;
                if (!bitSet.get(n)) {
                    bitSet.set(n, true);
                    queue[tail++] = n;
                }
            }

            int y = (idx >> 8) & 15;
            if (y == 0) {
                mask |= 4; // DOWN
            } else {
                int n = idx - 256;
                if (!bitSet.get(n)) {
                    bitSet.set(n, true);
                    queue[tail++] = n;
                }
            }
            if (y == 15) {
                mask |= 8; // UP
            } else {
                int n = idx + 256;
                if (!bitSet.get(n)) {
                    bitSet.set(n, true);
                    queue[tail++] = n;
                }
            }

            int z = (idx >> 4) & 15;
            if (z == 0) {
                mask |= 16; // NORTH
            } else {
                int n = idx - 16;
                if (!bitSet.get(n)) {
                    bitSet.set(n, true);
                    queue[tail++] = n;
                }
            }
            if (z == 15) {
                mask |= 32; // SOUTH
            } else {
                int n = idx + 16;
                if (!bitSet.get(n)) {
                    bitSet.set(n, true);
                    queue[tail++] = n;
                }
            }
        }
        return mask;
    }

    private static boolean affectsFlow(Fluid self, FluidState other) {
        return other.m_76178_() || other.m_76152_().m_6212_(self);
    }
}
