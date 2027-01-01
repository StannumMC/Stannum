package io.github.stannummc.stannum.compat;

import io.github.stannummc.stannum.natives.NativeNoiseBatch;
import it.unimi.dsi.fastutil.doubles.Double2DoubleFunction;
import it.unimi.dsi.fastutil.doubles.DoubleList;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.util.CubicSpline;
import net.minecraft.util.ToFloatFunction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.synth.BlendedNoise;
import net.minecraft.world.level.levelgen.synth.ImprovedNoise;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;

import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Seed-exact batch worldgen noise bridge connecting vanilla {@link BlendedNoise},
 * {@link DensityFunctions.Noise}, {@link DensityFunctions.ShiftedNoise},
 * {@link DensityFunctions.ShiftA}/{@link DensityFunctions.ShiftB}/{@link DensityFunctions.Shift},
 * {@link DensityFunctions.WeirdScaledSampler}, composite propagation nodes
 * ({@code Ap2}, {@code RangeChoice}, {@code Spline}), and {@code NoiseChunk} caches
 * ({@code FlatCache}, {@code CacheOnce}, {@code CacheAllInCell}) to ABI 8
 * {@link NativeNoiseBatch} AVX2 {@code f64x4} kernels.
 *
 * <p>Propagates {@code fillArray(double[], ContextProvider)} across the full Overworld and modded
 * density trees so {@link BlendedNoise} and fused {@link NativeNoiseBatch.NormalNoiseHandle}
 * evaluate entire vertical slices (49 points), 3D cells (128 points), 2D {@code FlatCache} grids
 * (25 points), and indexed branch subsets in single JNI calls with zero steady-state allocations.
 */
public final class BatchNoiseCompat {
    public static final boolean ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.batchNoise", "true"));
    public static final boolean FLAT_CACHE_ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.batchNoiseFlatCache", "true"));
    public static final boolean FLAT_CACHE_MISS_MEMO_ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.flatCacheMissMemo", "true"));
    public static final boolean COMPOSITE_ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.batchNoiseComposite", "true"));
    private static final int MIN_BATCH_POINTS = Integer.getInteger(
            "stannum.batchNoiseMinPoints", 4);
    private static final int MAX_HANDLE_CACHE = 4096;
    private static final int MAX_RECURSION_DEPTH = 32;
    private static final int MAX_Y_INDEP_DEPTH = 24;
    private static final int MAX_SPLINE_UNIQUE_COORDS = 16;
    private static final int MAX_SPLINE_DEPTH = 32;
    private static final double NORMAL_INPUT_FACTOR = 1.0181268882175227D;

    private static volatile boolean circuitTripped;

    private static final DensityFunction ZERO_DENSITY = resolveZeroDensity();
    private static final Class<?> CONSTANT_CLASS = ZERO_DENSITY != null ? ZERO_DENSITY.getClass() : null;
    private static final Class<?> SHIFT_A_CLASS = findClassByName(
            "net.minecraft.world.level.levelgen.DensityFunctions$ShiftA");
    private static final Class<?> SHIFT_B_CLASS = findClassByName(
            "net.minecraft.world.level.levelgen.DensityFunctions$ShiftB");
    private static final Class<?> BLEND_ALPHA_CLASS = findClassByName(
            "net.minecraft.world.level.levelgen.DensityFunctions$BlendAlpha");
    private static final Class<?> BLEND_OFFSET_CLASS = findClassByName(
            "net.minecraft.world.level.levelgen.DensityFunctions$BlendOffset");
    private static final Class<?> NOISE_CLASS = findClassByName(
            "net.minecraft.world.level.levelgen.DensityFunctions$Noise");
    private static final Field NOISE_Y_SCALE = findField(NOISE_CLASS, "f_208789_");
    private static final Class<?> SHIFTED_NOISE_CLASS = findClassByName(
            "net.minecraft.world.level.levelgen.DensityFunctions$ShiftedNoise");
    private static final Field SHIFTED_X = findField(SHIFTED_NOISE_CLASS, "f_208924_");
    private static final Field SHIFTED_Y = findField(SHIFTED_NOISE_CLASS, "f_208925_");
    private static final Field SHIFTED_Z = findField(SHIFTED_NOISE_CLASS, "f_208926_");
    private static final Field SHIFTED_Y_SCALE = findField(SHIFTED_NOISE_CLASS, "f_208928_");
    private static final Class<?> MAPPED_CLASS = findClassByName(
            "net.minecraft.world.level.levelgen.DensityFunctions$Mapped");
    private static final Field MAPPED_INPUT = findField(MAPPED_CLASS, "f_208655_");
    private static final Class<?> CLAMP_CLASS = findClassByName(
            "net.minecraft.world.level.levelgen.DensityFunctions$Clamp");
    private static final Field CLAMP_INPUT = findField(CLAMP_CLASS, "f_208584_");
    private static final Class<?> AP2_CLASS = findClassByName(
            "net.minecraft.world.level.levelgen.DensityFunctions$Ap2");
    private static final Field AP2_TYPE = findField(AP2_CLASS, "f_208397_");
    private static final Field AP2_ARG1 = findField(AP2_CLASS, "f_208398_");
    private static final Field AP2_ARG2 = findField(AP2_CLASS, "f_208399_");
    private static final Class<?> MUL_OR_ADD_CLASS = findClassByName(
            "net.minecraft.world.level.levelgen.DensityFunctions$MulOrAdd");
    private static final Field MUL_OR_ADD_INPUT = findField(MUL_OR_ADD_CLASS, "f_208747_");
    private static final Class<?> RANGE_CHOICE_CLASS = findClassByName(
            "net.minecraft.world.level.levelgen.DensityFunctions$RangeChoice");
    private static final Field RANGE_CHOICE_INPUT = findField(RANGE_CHOICE_CLASS, "f_208823_");
    private static final Field RANGE_CHOICE_IN = findField(RANGE_CHOICE_CLASS, "f_208826_");
    private static final Field RANGE_CHOICE_OUT = findField(RANGE_CHOICE_CLASS, "f_208827_");
    private static final Class<?> NOISE_CHUNK_BLEND_ALPHA_CLASS = findClassByName(
            "net.minecraft.world.level.levelgen.NoiseChunk$BlendAlpha");
    private static final Class<?> NOISE_CHUNK_BLEND_OFFSET_CLASS = findClassByName(
            "net.minecraft.world.level.levelgen.NoiseChunk$BlendOffset");
    private static final Field NORMAL_VALUE_FACTOR = findField(NormalNoise.class, "f_75373_");
    private static final Field NORMAL_FIRST = findField(NormalNoise.class, "f_75374_");
    private static final Field NORMAL_SECOND = findField(NormalNoise.class, "f_75375_");
    private static final Field PERLIN_OCTAVES = findField(PerlinNoise.class, "f_75390_");
    private static final Field PERLIN_AMPLITUDES = findField(PerlinNoise.class, "f_75391_");
    private static final Field PERLIN_VALUE_FACTOR = findField(PerlinNoise.class, "f_75392_");
    private static final Field PERLIN_INPUT_FACTOR = findField(PerlinNoise.class, "f_75393_");
    private static final Field RARITY_MAPPER_FN = findFieldByName(
            "net.minecraft.world.level.levelgen.DensityFunctions$WeirdScaledSampler$RarityValueMapper", "f_208463_");

    private static final ReferenceQueue<Object> HANDLE_QUEUE = new ReferenceQueue<>();
    private static final ConcurrentHashMap<WeakIdentityKey, BlendedEntry> BLENDED_CACHE =
            new ConcurrentHashMap<>(64);
    private static final ConcurrentHashMap<WeakIdentityKey, NormalNoisePlan> NORMAL_CACHE =
            new ConcurrentHashMap<>(128);
    private static final ConcurrentHashMap<WeakIdentityKey, PrecomputedSplinePlan> SPLINE_CACHE =
            new ConcurrentHashMap<>(128);
    private static final ThreadLocal<ProbeKey> PROBE_KEY = ThreadLocal.withInitial(ProbeKey::new);
    private static final ThreadLocal<ScratchStack> SCRATCH = ThreadLocal.withInitial(ScratchStack::new);

    private BatchNoiseCompat() {}

    public interface NoiseChunkAccess {
        int stannum$cellCountY();

        int stannum$cellNoiseMinY();

        int stannum$firstNoiseX();

        int stannum$firstNoiseZ();

        int stannum$xzSize();

        int stannum$cellWidth();

        int stannum$cellHeight();

        int stannum$cellStartBlockX();

        int stannum$cellStartBlockY();

        int stannum$cellStartBlockZ();

        int stannum$inCellX();

        int stannum$inCellZ();

        long stannum$arrayInterpolationCounter();

        void stannum$finishSliceFill(int lastCellStartBlockY, int count, int lastArrayIndex);

        void stannum$finishCellFill(int lastInCellX, int lastInCellZ, int count);
    }

    public interface SliceProviderAccess {
        NoiseChunk stannum$noiseChunk();
    }

    public static boolean isActive() {
        return ENABLED && !circuitTripped && NativeNoiseBatch.isAvailable();
    }

    // ============================= LEAF NOISE KERNELS =============================

    /**
     * Batch {@code BlendedNoise.fillArray(double[], ContextProvider)}.
     *
     * @return {@code true} if {@code array} was completely filled; {@code false} to run vanilla path.
     */
    public static boolean tryFillBlended(BlendedNoise noise, double[] array,
                                         DensityFunction.ContextProvider provider) {
        if (noise == null || array == null || provider == null
                || array.length < MIN_BATCH_POINTS || !isActive()) {
            return false;
        }
        try {
            NativeNoiseBatch.BlendedHandle handle = resolveBlendedHandle(noise);
            if (handle == null) {
                return false;
            }
            int n = array.length;
            if (provider instanceof SliceProviderAccess sliceAccess) {
                NoiseChunk raw = sliceAccess.stannum$noiseChunk();
                if (raw instanceof NoiseChunkAccess chunk && n == chunk.stannum$cellCountY() + 1) {
                    int x0 = chunk.stannum$cellStartBlockX() + chunk.stannum$inCellX();
                    int z0 = chunk.stannum$cellStartBlockZ() + chunk.stannum$inCellZ();
                    int cellHeight = chunk.stannum$cellHeight();
                    int minY = chunk.stannum$cellNoiseMinY();
                    int y0 = minY * cellHeight;
                    if (handle.evalGrid(x0, 0, 1, y0, cellHeight, n, z0, 0, 1,
                            NativeNoiseBatch.ORDER_XZY, array, 0)) {
                        chunk.stannum$finishSliceFill((n - 1 + minY) * cellHeight, n, n - 1);
                        return true;
                    }
                    return false;
                }
            }
            if (provider instanceof NoiseChunkAccess chunk) {
                int cw = chunk.stannum$cellWidth();
                int ch = chunk.stannum$cellHeight();
                if (cw > 0 && ch > 0 && n == ch * cw * cw) {
                    int x0 = chunk.stannum$cellStartBlockX();
                    int y0 = chunk.stannum$cellStartBlockY() + ch - 1;
                    int z0 = chunk.stannum$cellStartBlockZ();
                    if (handle.evalGrid(x0, 1, cw, y0, -1, ch, z0, 1, cw,
                            NativeNoiseBatch.ORDER_YXZ, array, 0)) {
                        chunk.stannum$finishCellFill(cw - 1, cw - 1, n);
                        return true;
                    }
                    return false;
                }
            }
            if (provider instanceof FlatGridContextProvider flat && n == flat.total) {
                return handle.evalGrid(flat.firstBlockX, flat.step, flat.side,
                        0, 0, 1,
                        flat.firstBlockZ, flat.step, flat.side,
                        NativeNoiseBatch.ORDER_XYZ, array, 0);
            }
            if (provider instanceof Quart3DGridContextProvider q3d && n == q3d.total) {
                return handle.evalGrid(q3d.firstBlockX, q3d.step, q3d.nx,
                        q3d.firstBlockY, q3d.step, q3d.ny,
                        q3d.firstBlockZ, q3d.step, q3d.nz,
                        NativeNoiseBatch.ORDER_YXZ, array, 0);
            }
            ScratchFrame frame = acquireFrame(n);
            if (frame == null) {
                return false;
            }
            try {
                int[] ix = frame.ix;
                int[] iy = frame.iy;
                int[] iz = frame.iz;
                fillRawIntCoords(provider, n, ix, iy, iz);
                return handle.evalCoords(ix, iy, iz, array, n);
            } finally {
                releaseFrame();
            }
        } catch (Throwable failure) {
            trip("BatchNoiseCompat.tryFillBlended", failure);
            return false;
        }
    }

    /**
     * Batch {@code DensityFunctions$Noise.fillArray(double[], ContextProvider)}.
     */
    public static boolean tryFillNoise(DensityFunction.NoiseHolder holder, double xzScale, double yScale,
                                       double[] array, DensityFunction.ContextProvider provider) {
        if (holder == null || array == null || provider == null
                || array.length < MIN_BATCH_POINTS || !isActive()) {
            return false;
        }
        NormalNoise normal = holder.f_223998_();
        if (normal == null) {
            return false;
        }
        try {
            int n = array.length;
            if (yScale == 0.0D && provider instanceof SliceProviderAccess sliceAccess) {
                NoiseChunk raw = sliceAccess.stannum$noiseChunk();
                if (raw instanceof NoiseChunkAccess chunk && n == chunk.stannum$cellCountY() + 1) {
                    double sx = (double) (chunk.stannum$cellStartBlockX() + chunk.stannum$inCellX()) * xzScale;
                    double sz = (double) (chunk.stannum$cellStartBlockZ() + chunk.stannum$inCellZ()) * xzScale;
                    Arrays.fill(array, holder.m_224006_(sx, 0.0D, sz));
                    int ch = chunk.stannum$cellHeight();
                    int minY = chunk.stannum$cellNoiseMinY();
                    chunk.stannum$finishSliceFill((n - 1 + minY) * ch, n, n - 1);
                    return true;
                }
            }
            NormalNoisePlan plan = resolveNormalPlan(normal);
            if (plan == null) {
                return false;
            }
            if (plan.supportsGrid()) {
                if (provider instanceof SliceProviderAccess sliceAccess) {
                    NoiseChunk raw = sliceAccess.stannum$noiseChunk();
                    if (raw instanceof NoiseChunkAccess chunk && n == chunk.stannum$cellCountY() + 1) {
                        double x0 = (double) (chunk.stannum$cellStartBlockX() + chunk.stannum$inCellX()) * xzScale;
                        double z0 = (double) (chunk.stannum$cellStartBlockZ() + chunk.stannum$inCellZ()) * xzScale;
                        int ch = chunk.stannum$cellHeight();
                        int minY = chunk.stannum$cellNoiseMinY();
                        double y0 = (double) (minY * ch) * yScale;
                        double dy = (double) ch * yScale;
                        if (plan.evalGrid(x0, 0.0D, 1, y0, dy, n, z0, 0.0D, 1,
                                NativeNoiseBatch.ORDER_XZY, array, 0)) {
                            chunk.stannum$finishSliceFill((n - 1 + minY) * ch, n, n - 1);
                            return true;
                        }
                        return false;
                    }
                }
                if (provider instanceof NoiseChunkAccess chunk) {
                    int cw = chunk.stannum$cellWidth();
                    int ch = chunk.stannum$cellHeight();
                    if (cw > 0 && ch > 0 && n == ch * cw * cw) {
                        double x0 = (double) chunk.stannum$cellStartBlockX() * xzScale;
                        double y0 = (double) (chunk.stannum$cellStartBlockY() + ch - 1) * yScale;
                        double z0 = (double) chunk.stannum$cellStartBlockZ() * xzScale;
                        if (plan.evalGrid(x0, xzScale, cw, y0, -yScale, ch, z0, xzScale, cw,
                                NativeNoiseBatch.ORDER_YXZ, array, 0)) {
                            chunk.stannum$finishCellFill(cw - 1, cw - 1, n);
                            return true;
                        }
                        return false;
                    }
                }
                if (provider instanceof FlatGridContextProvider flat && n == flat.total) {
                    double x0 = (double) flat.firstBlockX * xzScale;
                    double z0 = (double) flat.firstBlockZ * xzScale;
                    double step = (double) flat.step * xzScale;
                    if (plan.evalGrid(x0, step, flat.side, 0.0D, 0.0D, 1, z0, step, flat.side,
                            NativeNoiseBatch.ORDER_XYZ, array, 0)) {
                        return true;
                    }
                    return false;
                }
                if (provider instanceof Quart3DGridContextProvider q3d && n == q3d.total) {
                    return tryFillNoiseQuart3D(plan, xzScale, yScale, array, q3d);
                }
            }
            ScratchFrame frame = acquireFrame(n);
            if (frame == null) {
                return false;
            }
            try {
                double[] xs = frame.xs;
                double[] ys = frame.ys;
                double[] zs = frame.zs;
                int coordMode = fillScaledCoords(provider, n, xzScale, yScale, xs, ys, zs);
                if (!plan.evalCoords(xs, ys, zs, array, n, frame)) {
                    for (int i = 0; i < n; i++) {
                        array[i] = holder.m_224006_(xs[i], ys[i], zs[i]);
                    }
                }
                commitCoordMode(provider, coordMode, n);
                return true;
            } finally {
                releaseFrame();
            }
        } catch (Throwable failure) {
            trip("BatchNoiseCompat.tryFillNoise", failure);
            return false;
        }
    }

    /**
     * Batch {@code DensityFunctions$ShiftedNoise.fillArray(double[], ContextProvider)}.
     */
    public static boolean tryFillShiftedNoise(DensityFunction shiftX, DensityFunction shiftY, DensityFunction shiftZ,
                                              double xzScale, double yScale, DensityFunction.NoiseHolder holder,
                                              double[] array, DensityFunction.ContextProvider provider) {
        if (holder == null || array == null || provider == null
                || array.length < MIN_BATCH_POINTS || !isActive()) {
            return false;
        }
        NormalNoise normal = holder.f_223998_();
        if (normal == null) {
            return false;
        }
        try {
            NormalNoisePlan plan = resolveNormalPlan(normal);
            if (plan == null) {
                return false;
            }
            int n = array.length;
            if (yScale == 0.0D
                    && provider instanceof Quart3DGridContextProvider q3d
                    && n == q3d.total
                    && q3d.ny > 1) {
                if (tryFillShiftedNoiseQuart3D(shiftX, shiftY, shiftZ, xzScale, holder, plan, array, q3d)) {
                    return true;
                }
            }
            ScratchFrame frame = acquireFrame(n);
            if (frame == null) {
                return false;
            }
            try {
                double[] sx = null;
                double[] sy = null;
                double[] sz = null;
                if (!isZeroConstant(shiftX)) {
                    sx = frame.exactShiftX(n);
                    shiftX.m_207362_(sx, provider);
                }
                if (!isZeroConstant(shiftY)) {
                    sy = frame.exactShiftY(n);
                    shiftY.m_207362_(sy, provider);
                }
                if (!isZeroConstant(shiftZ)) {
                    sz = frame.exactShiftZ(n);
                    shiftZ.m_207362_(sz, provider);
                }
                double[] xs = frame.xs;
                double[] ys = frame.ys;
                double[] zs = frame.zs;
                int coordMode = fillScaledCoords(provider, n, xzScale, yScale, xs, ys, zs);
                if (sx != null) {
                    for (int i = 0; i < n; i++) {
                        xs[i] += sx[i];
                    }
                }
                if (sy != null) {
                    for (int i = 0; i < n; i++) {
                        ys[i] += sy[i];
                    }
                }
                if (sz != null) {
                    for (int i = 0; i < n; i++) {
                        zs[i] += sz[i];
                    }
                }
                if (!plan.evalCoords(xs, ys, zs, array, n, frame)) {
                    for (int i = 0; i < n; i++) {
                        array[i] = holder.m_224006_(xs[i], ys[i], zs[i]);
                    }
                }
                commitCoordMode(provider, coordMode, n);
                return true;
            } finally {
                releaseFrame();
            }
        } catch (Throwable failure) {
            trip("BatchNoiseCompat.tryFillShiftedNoise", failure);
            return false;
        }
    }

    /** Batch {@code DensityFunctions$ShiftA.fillArray}: {@code compute(x, 0, z) * 4.0}. */
    public static boolean tryFillShiftA(DensityFunction.NoiseHolder holder, double[] array,
                                        DensityFunction.ContextProvider provider) {
        return tryFillShiftInternal(0, holder, array, provider);
    }

    /** Batch {@code DensityFunctions$ShiftB.fillArray}: {@code compute(z, x, 0) * 4.0}. */
    public static boolean tryFillShiftB(DensityFunction.NoiseHolder holder, double[] array,
                                        DensityFunction.ContextProvider provider) {
        return tryFillShiftInternal(1, holder, array, provider);
    }

    /** Batch {@code DensityFunctions$Shift.fillArray}: {@code compute(x, y, z) * 4.0}. */
    public static boolean tryFillShift(DensityFunction.NoiseHolder holder, double[] array,
                                       DensityFunction.ContextProvider provider) {
        return tryFillShiftInternal(2, holder, array, provider);
    }

    private static boolean tryFillShiftInternal(int kind, DensityFunction.NoiseHolder holder,
                                                double[] array, DensityFunction.ContextProvider provider) {
        if (holder == null || array == null || provider == null
                || array.length < MIN_BATCH_POINTS || !isActive()) {
            return false;
        }
        NormalNoise normal = holder.f_223998_();
        if (normal == null) {
            return false;
        }
        try {
            int n = array.length;
            // ShiftA and ShiftB do not depend on Y: on a vertical slice, all points share identical (x, z).
            if (kind != 2 && provider instanceof SliceProviderAccess sliceAccess) {
                NoiseChunk raw = sliceAccess.stannum$noiseChunk();
                if (raw instanceof NoiseChunkAccess chunk && n == chunk.stannum$cellCountY() + 1) {
                    double bx = chunk.stannum$cellStartBlockX() + chunk.stannum$inCellX();
                    double bz = chunk.stannum$cellStartBlockZ() + chunk.stannum$inCellZ();
                    double value = kind == 0
                            ? holder.m_224006_(bx * 0.25D, 0.0D, bz * 0.25D) * 4.0D
                            : holder.m_224006_(bz * 0.25D, bx * 0.25D, 0.0D) * 4.0D;
                    Arrays.fill(array, value);
                    int cellHeight = chunk.stannum$cellHeight();
                    int minY = chunk.stannum$cellNoiseMinY();
                    chunk.stannum$finishSliceFill((n - 1 + minY) * cellHeight, n, n - 1);
                    return true;
                }
            }
            NormalNoisePlan plan = resolveNormalPlan(normal);
            if (plan == null) {
                return false;
            }
            if (plan.supportsGrid()) {
                if (kind == 2 && provider instanceof SliceProviderAccess sliceAccess) {
                    NoiseChunk raw = sliceAccess.stannum$noiseChunk();
                    if (raw instanceof NoiseChunkAccess chunk && n == chunk.stannum$cellCountY() + 1) {
                        double x0 = (double) (chunk.stannum$cellStartBlockX() + chunk.stannum$inCellX()) * 0.25D;
                        double z0 = (double) (chunk.stannum$cellStartBlockZ() + chunk.stannum$inCellZ()) * 0.25D;
                        int ch = chunk.stannum$cellHeight();
                        int minY = chunk.stannum$cellNoiseMinY();
                        double y0 = (double) (minY * ch) * 0.25D;
                        double dy = (double) ch * 0.25D;
                        if (plan.evalGrid(x0, 0.0D, 1, y0, dy, n, z0, 0.0D, 1,
                                NativeNoiseBatch.ORDER_XZY, array, 0)) {
                            scaleArrayInPlace(array, n, 4.0D);
                            chunk.stannum$finishSliceFill((n - 1 + minY) * ch, n, n - 1);
                            return true;
                        }
                        return false;
                    }
                }
                if (kind == 2 && provider instanceof NoiseChunkAccess chunk) {
                    int cw = chunk.stannum$cellWidth();
                    int ch = chunk.stannum$cellHeight();
                    if (cw > 0 && ch > 0 && n == ch * cw * cw) {
                        double x0 = (double) chunk.stannum$cellStartBlockX() * 0.25D;
                        double y0 = (double) (chunk.stannum$cellStartBlockY() + ch - 1) * 0.25D;
                        double z0 = (double) chunk.stannum$cellStartBlockZ() * 0.25D;
                        if (plan.evalGrid(x0, 0.25D, cw, y0, -0.25D, ch, z0, 0.25D, cw,
                                NativeNoiseBatch.ORDER_YXZ, array, 0)) {
                            scaleArrayInPlace(array, n, 4.0D);
                            chunk.stannum$finishCellFill(cw - 1, cw - 1, n);
                            return true;
                        }
                        return false;
                    }
                }
                if (provider instanceof FlatGridContextProvider flat && n == flat.total) {
                    double bx0 = (double) flat.firstBlockX * 0.25D;
                    double bz0 = (double) flat.firstBlockZ * 0.25D;
                    double step = (double) flat.step * 0.25D;
                    boolean ok;
                    if (kind == 1) {
                        // ShiftB evaluates (bz, bx, 0): ORDER_YXZ writes out[(iy * nx + ix) * 1 + 0]
                        // with iy = gridX (y = bx) and ix = gridZ (x = bz), matching FlatGrid [gridX * side + gridZ].
                        ok = plan.evalGrid(bz0, step, flat.side, bx0, step, flat.side, 0.0D, 0.0D, 1,
                                NativeNoiseBatch.ORDER_YXZ, array, 0);
                    } else {
                        ok = plan.evalGrid(bx0, step, flat.side, 0.0D, 0.0D, 1, bz0, step, flat.side,
                                NativeNoiseBatch.ORDER_XYZ, array, 0);
                    }
                    if (ok) {
                        scaleArrayInPlace(array, n, 4.0D);
                        return true;
                    }
                    return false;
                }
                if (provider instanceof Quart3DGridContextProvider q3d && n == q3d.total) {
                    return tryFillShiftQuart3D(kind, plan, array, q3d);
                }
            }
            ScratchFrame frame = acquireFrame(n);
            if (frame == null) {
                return false;
            }
            try {
                double[] xs = frame.xs;
                double[] ys = frame.ys;
                double[] zs = frame.zs;
                int coordMode = fillShiftCoords(kind, provider, n, xs, ys, zs);
                if (!plan.evalCoords(xs, ys, zs, array, n, frame)) {
                    return false;
                }
                scaleArrayInPlace(array, n, 4.0D);
                commitCoordMode(provider, coordMode, n);
                return true;
            } finally {
                releaseFrame();
            }
        } catch (Throwable failure) {
            trip("BatchNoiseCompat.tryFillShift", failure);
            return false;
        }
    }

    /** Batch {@code DensityFunctions$WeirdScaledSampler.fillArray}. */
    public static boolean tryFillWeirdScaled(DensityFunction input, DensityFunction.NoiseHolder holder,
                                             Object mapper,
                                             double[] array, DensityFunction.ContextProvider provider) {
        if (input == null || holder == null || mapper == null || array == null || provider == null
                || array.length < MIN_BATCH_POINTS || !isActive()) {
            return false;
        }
        NormalNoise normal = holder.f_223998_();
        Double2DoubleFunction mapperFn = resolveRarityMapper(mapper);
        if (normal == null || mapperFn == null) {
            return false;
        }
        try {
            NormalNoisePlan plan = resolveNormalPlan(normal);
            if (plan == null) {
                return false;
            }
            int n = array.length;
            ScratchFrame frame = acquireFrame(n);
            if (frame == null) {
                return false;
            }
            try {
                // Evaluate child input identically to TransformerWithContext.fillArray.
                input.m_207362_(array, provider);
                double[] xs = frame.xs;
                double[] ys = frame.ys;
                double[] zs = frame.zs;
                double[] rarities = frame.rarities;
                int coordMode = fillRawIntCoordsToDouble(provider, n, xs, ys, zs);
                for (int i = 0; i < n; i++) {
                    double rarity = mapperFn.get(array[i]);
                    rarities[i] = rarity;
                    xs[i] /= rarity;
                    ys[i] /= rarity;
                    zs[i] /= rarity;
                }
                if (!plan.evalCoords(xs, ys, zs, array, n, frame)) {
                    for (int i = 0; i < n; i++) {
                        array[i] = holder.m_224006_(xs[i], ys[i], zs[i]);
                    }
                }
                for (int i = 0; i < n; i++) {
                    array[i] = rarities[i] * Math.abs(array[i]);
                }
                commitCoordMode(provider, coordMode, n);
                return true;
            } finally {
                releaseFrame();
            }
        } catch (Throwable failure) {
            trip("BatchNoiseCompat.tryFillWeirdScaled", failure);
            return false;
        }
    }

    // ============================= COMPOSITE PROPAGATION NODES =============================

    /**
     * Batch {@code DensityFunctions$Ap2.fillArray(double[], ContextProvider)} for all four types
     * ({@code ADD=0}, {@code MUL=1}, {@code MIN=2}, {@code MAX=3}), preserving exact vanilla
     * short-circuit, NaN, and signed-zero semantics while keeping {@code arg2} batched via
     * {@link IndexedContextProvider} on partial active subsets.
     */
    public static boolean tryFillAp2(Object type, DensityFunction arg1, DensityFunction arg2,
                                     double[] array, DensityFunction.ContextProvider provider) {
        if (!COMPOSITE_ENABLED || !isActive() || array == null || provider == null
                || arg1 == null || arg2 == null || !(type instanceof Enum<?> enumType)) {
            return false;
        }
        int n = array.length;
        if (n == 0) {
            return true;
        }
        if (n < MIN_BATCH_POINTS) {
            return false;
        }
        int ord = enumType.ordinal();
        if (ord < 0 || ord > 3) {
            return false;
        }
        ScratchFrame frame = acquireFrame(n);
        if (frame == null) {
            return false;
        }
        try {
            arg1.m_207362_(array, provider);
            switch (ord) {
                case 0 -> { // ADD
                    double[] aux = frame.exactAux(n);
                    arg2.m_207362_(aux, provider);
                    for (int i = 0; i < n; i++) {
                        array[i] += aux[i];
                    }
                }
                case 1 -> { // MUL: active iff a != 0.0 (NaN evaluates arg2; -0.0 becomes +0.0)
                    int[] idx = frame.activeIdx;
                    int active = 0;
                    for (int i = 0; i < n; i++) {
                        double a = array[i];
                        if (a == 0.0D) {
                            array[i] = 0.0D;
                        } else {
                            idx[active++] = i;
                        }
                    }
                    if (active == n) {
                        double[] aux = frame.exactAux(n);
                        arg2.m_207362_(aux, provider);
                        for (int i = 0; i < n; i++) {
                            array[i] *= aux[i];
                        }
                    } else if (active >= MIN_BATCH_POINTS) {
                        frame.indexedProvider.reset(provider, idx, active);
                        double[] sub = frame.exactSub(active);
                        arg2.m_207362_(sub, frame.indexedProvider);
                        for (int k = 0; k < active; k++) {
                            int i = idx[k];
                            array[i] *= sub[k];
                        }
                    } else if (active > 0) {
                        for (int k = 0; k < active; k++) {
                            int i = idx[k];
                            array[i] *= arg2.m_207386_(provider.m_207263_(i));
                        }
                    }
                }
                case 2 -> { // MIN: active iff !(a < min2) (matches dcmpg; ifge including NaN)
                    double min2 = arg2.m_207402_();
                    int[] idx = frame.activeIdx;
                    int active = 0;
                    for (int i = 0; i < n; i++) {
                        if (!(array[i] < min2)) {
                            idx[active++] = i;
                        }
                    }
                    if (active == n) {
                        double[] aux = frame.exactAux(n);
                        arg2.m_207362_(aux, provider);
                        for (int i = 0; i < n; i++) {
                            array[i] = Math.min(array[i], aux[i]);
                        }
                    } else if (active >= MIN_BATCH_POINTS) {
                        frame.indexedProvider.reset(provider, idx, active);
                        double[] sub = frame.exactSub(active);
                        arg2.m_207362_(sub, frame.indexedProvider);
                        for (int k = 0; k < active; k++) {
                            int i = idx[k];
                            array[i] = Math.min(array[i], sub[k]);
                        }
                    } else if (active > 0) {
                        for (int k = 0; k < active; k++) {
                            int i = idx[k];
                            array[i] = Math.min(array[i], arg2.m_207386_(provider.m_207263_(i)));
                        }
                    }
                }
                case 3 -> { // MAX: active iff !(a > max2) (matches dcmpl; ifle including NaN)
                    double max2 = arg2.m_207401_();
                    int[] idx = frame.activeIdx;
                    int active = 0;
                    for (int i = 0; i < n; i++) {
                        if (!(array[i] > max2)) {
                            idx[active++] = i;
                        }
                    }
                    if (active == n) {
                        double[] aux = frame.exactAux(n);
                        arg2.m_207362_(aux, provider);
                        for (int i = 0; i < n; i++) {
                            array[i] = Math.max(array[i], aux[i]);
                        }
                    } else if (active >= MIN_BATCH_POINTS) {
                        frame.indexedProvider.reset(provider, idx, active);
                        double[] sub = frame.exactSub(active);
                        arg2.m_207362_(sub, frame.indexedProvider);
                        for (int k = 0; k < active; k++) {
                            int i = idx[k];
                            array[i] = Math.max(array[i], sub[k]);
                        }
                    } else if (active > 0) {
                        for (int k = 0; k < active; k++) {
                            int i = idx[k];
                            array[i] = Math.max(array[i], arg2.m_207386_(provider.m_207263_(i)));
                        }
                    }
                }
                default -> {
                    return false;
                }
            }
            return true;
        } catch (Throwable failure) {
            trip("BatchNoiseCompat.tryFillAp2", failure);
            return false;
        } finally {
            releaseFrame();
        }
    }

    /**
     * Batch {@code DensityFunctions$RangeChoice.fillArray(double[], ContextProvider)}.
     * Evaluates {@code input} in batch, then routes uniform slices directly to the chosen branch
     * and mixed slices through {@link IndexedContextProvider} per active branch.
     */
    public static boolean tryFillRangeChoice(DensityFunction input, double minInclusive, double maxExclusive,
                                             DensityFunction whenInRange, DensityFunction whenOutOfRange,
                                             double[] array, DensityFunction.ContextProvider provider) {
        if (!COMPOSITE_ENABLED || !isActive() || input == null || whenInRange == null || whenOutOfRange == null
                || array == null || provider == null) {
            return false;
        }
        int n = array.length;
        if (n == 0) {
            return true;
        }
        if (n < MIN_BATCH_POINTS) {
            return false;
        }
        ScratchFrame frame = acquireFrame(n);
        if (frame == null) {
            return false;
        }
        try {
            input.m_207362_(array, provider);
            int[] inIdx = frame.activeIdx;
            int[] outIdx = frame.auxIdx;
            int inCount = 0;
            int outCount = 0;
            for (int i = 0; i < n; i++) {
                double v = array[i];
                if (v >= minInclusive && v < maxExclusive) {
                    inIdx[inCount++] = i;
                } else {
                    outIdx[outCount++] = i;
                }
            }
            if (inCount == n) {
                whenInRange.m_207362_(array, provider);
                return true;
            }
            if (outCount == n) {
                whenOutOfRange.m_207362_(array, provider);
                return true;
            }
            if (inCount >= MIN_BATCH_POINTS) {
                frame.indexedProvider.reset(provider, inIdx, inCount);
                double[] sub = frame.exactSub(inCount);
                whenInRange.m_207362_(sub, frame.indexedProvider);
                for (int k = 0; k < inCount; k++) {
                    array[inIdx[k]] = sub[k];
                }
            } else {
                for (int k = 0; k < inCount; k++) {
                    int i = inIdx[k];
                    array[i] = whenInRange.m_207386_(provider.m_207263_(i));
                }
            }
            if (outCount >= MIN_BATCH_POINTS) {
                frame.indexedProvider.reset(provider, outIdx, outCount);
                double[] sub = frame.exactSub(outCount);
                whenOutOfRange.m_207362_(sub, frame.indexedProvider);
                for (int k = 0; k < outCount; k++) {
                    array[outIdx[k]] = sub[k];
                }
            } else {
                for (int k = 0; k < outCount; k++) {
                    int i = outIdx[k];
                    array[i] = whenOutOfRange.m_207386_(provider.m_207263_(i));
                }
            }
            return true;
        } catch (Throwable failure) {
            trip("BatchNoiseCompat.tryFillRangeChoice", failure);
            return false;
        } finally {
            releaseFrame();
        }
    }

    /**
     * Batch {@code DensityFunctions$Spline.fillArray(double[], ContextProvider)}.
     * Deduplicates all unique coordinate {@link DensityFunction}s inside the {@link CubicSpline},
     * batch-evaluates each once via {@code fillArray}, and evaluates vanilla's exact
     * {@link CubicSpline#m_183321_} with zero {@code Spline$Point} allocations.
     */
    public static boolean tryFillSpline(DensityFunctions.Spline spline, double[] array,
                                        DensityFunction.ContextProvider provider) {
        if (!COMPOSITE_ENABLED || !isActive() || spline == null || array == null || provider == null) {
            return false;
        }
        int n = array.length;
        if (n == 0) {
            return true;
        }
        if (n < MIN_BATCH_POINTS) {
            return false;
        }
        try {
            PrecomputedSplinePlan plan = resolveSplinePlan(spline);
            if (plan == null) {
                return false;
            }
            if (plan.isConstant) {
                Arrays.fill(array, plan.constantValue);
                return true;
            }
            if (plan.allYIndependent
                    && provider instanceof Quart3DGridContextProvider q3d
                    && n == q3d.total
                    && q3d.ny > 1) {
                if (tryFillSplineQuart3D(plan, array, q3d)) {
                    return true;
                }
            }
            ScratchFrame frame = acquireFrame(n);
            if (frame == null) {
                return false;
            }
            try {
                return plan.fill(frame, provider, array, n);
            } finally {
                releaseFrame();
            }
        } catch (Throwable failure) {
            trip("BatchNoiseCompat.tryFillSpline", failure);
            return false;
        }
    }

    // ============================= NOISECHUNK CACHES =============================

    /**
     * Batch {@code NoiseChunk$FlatCache.<init>} 2D grid fill (typically 5x5 = 25 quart points),
     * routing through {@link DensityFunction#m_207362_} so {@code ShiftA}/{@code ShiftB}/{@code ShiftedNoise}
     * execute via AVX2 {@link NativeNoiseBatch} with zero {@code SinglePointContext} allocations.
     */
    public static boolean tryFillFlatCache(NoiseChunk chunk, DensityFunction function, double[][] values) {
        if (!FLAT_CACHE_ENABLED || chunk == null || function == null || values == null || !isActive()
                || !(chunk instanceof NoiseChunkAccess access)) {
            return false;
        }
        int xzSize = access.stannum$xzSize();
        int side = xzSize + 1;
        if (side < 2 || values.length != side || values[0] == null || values[0].length != side) {
            return false;
        }
        int total = side * side;
        if (total < MIN_BATCH_POINTS) {
            return false;
        }
        ScratchFrame frame = acquireFrame(total);
        if (frame == null) {
            return false;
        }
        try {
            double[] flatOut = frame.exactFlat(total);
            FlatGridContextProvider gridProvider = frame.flatProvider;
            gridProvider.reset(
                    QuartPos.m_175402_(access.stannum$firstNoiseX()),
                    QuartPos.m_175402_(access.stannum$firstNoiseZ()),
                    4,
                    side);
            function.m_207362_(flatOut, gridProvider);
            for (int x = 0; x < side; x++) {
                System.arraycopy(flatOut, x * side, values[x], 0, side);
            }
            return true;
        } catch (Throwable failure) {
            trip("BatchNoiseCompat.tryFillFlatCache", failure);
            return false;
        } finally {
            releaseFrame();
        }
    }

    /**
     * Batch {@code NoiseChunk$FlatCache.fillArray(double[], ContextProvider)}.
     * Serves in-bounds quart coordinates directly from {@code values[][]} (collapsing vertical
     * slices to {@link Arrays#fill}) and batches any out-of-bounds points via {@code filler.fillArray}.
     */
    public static boolean tryFillFlatCacheArray(NoiseChunk chunk, DensityFunction filler, double[][] values,
                                                double[] array, DensityFunction.ContextProvider provider) {
        if (!COMPOSITE_ENABLED || !FLAT_CACHE_ENABLED || !isActive()
                || !(chunk instanceof NoiseChunkAccess access)
                || filler == null || values == null || array == null || provider == null) {
            return false;
        }
        int n = array.length;
        if (n == 0) {
            return true;
        }
        int len = values.length;
        if (len <= 0) {
            return false;
        }
        int firstX = access.stannum$firstNoiseX();
        int firstZ = access.stannum$firstNoiseZ();
        try {
            if (provider instanceof SliceProviderAccess sliceAccess) {
                NoiseChunk raw = sliceAccess.stannum$noiseChunk();
                if (raw instanceof NoiseChunkAccess sc && n == sc.stannum$cellCountY() + 1) {
                    int bx = sc.stannum$cellStartBlockX() + sc.stannum$inCellX();
                    int bz = sc.stannum$cellStartBlockZ() + sc.stannum$inCellZ();
                    int ix = QuartPos.m_175400_(bx) - firstX;
                    int iz = QuartPos.m_175400_(bz) - firstZ;
                    if (ix >= 0 && iz >= 0 && ix < len && iz < len) {
                        Arrays.fill(array, values[ix][iz]);
                        int ch = sc.stannum$cellHeight();
                        int minY = sc.stannum$cellNoiseMinY();
                        sc.stannum$finishSliceFill((n - 1 + minY) * ch, n, n - 1);
                        return true;
                    }
                    filler.m_207362_(array, provider);
                    return true;
                }
            }
            if (provider instanceof NoiseChunkAccess cell) {
                int cw = cell.stannum$cellWidth();
                int ch = cell.stannum$cellHeight();
                if (cw > 0 && ch > 0 && n == ch * cw * cw) {
                    int bx0 = cell.stannum$cellStartBlockX();
                    int bz0 = cell.stannum$cellStartBlockZ();
                    int qxMin = QuartPos.m_175400_(bx0) - firstX;
                    int qxMax = QuartPos.m_175400_(bx0 + cw - 1) - firstX;
                    int qzMin = QuartPos.m_175400_(bz0) - firstZ;
                    int qzMax = QuartPos.m_175400_(bz0 + cw - 1) - firstZ;
                    if (qxMin >= 0 && qzMin >= 0 && qxMax < len && qzMax < len) {
                        int idx = 0;
                        for (int y = ch - 1; y >= 0; y--) {
                            for (int x = 0; x < cw; x++) {
                                double[] col = values[QuartPos.m_175400_(bx0 + x) - firstX];
                                for (int z = 0; z < cw; z++) {
                                    array[idx++] = col[QuartPos.m_175400_(bz0 + z) - firstZ];
                                }
                            }
                        }
                        cell.stannum$finishCellFill(cw - 1, cw - 1, n);
                        return true;
                    }
                    if (qxMax < 0 || qzMax < 0 || qxMin >= len || qzMin >= len) {
                        filler.m_207362_(array, provider);
                        return true;
                    }
                }
            }
            if (provider instanceof Quart3DGridContextProvider q3d && n == q3d.total) {
                if (tryFillFlatCacheQuart3D(firstX, firstZ, len, values, filler, array, q3d)) {
                    return true;
                }
            }
            if (n < MIN_BATCH_POINTS) {
                return false;
            }
            ScratchFrame frame = acquireFrame(n);
            if (frame == null) {
                return false;
            }
            try {
                int[] bx = frame.ix;
                int[] by = frame.iy;
                int[] bz = frame.iz;
                fillRawIntCoords(provider, n, bx, by, bz);
                int[] oobIdx = frame.activeIdx;
                int oobCount = 0;
                for (int i = 0; i < n; i++) {
                    int ix = QuartPos.m_175400_(bx[i]) - firstX;
                    int iz = QuartPos.m_175400_(bz[i]) - firstZ;
                    if (ix >= 0 && iz >= 0 && ix < len && iz < len) {
                        array[i] = values[ix][iz];
                    } else {
                        oobIdx[oobCount++] = i;
                    }
                }
                if (oobCount == n) {
                    filler.m_207362_(array, provider);
                } else if (oobCount >= MIN_BATCH_POINTS) {
                    frame.indexedProvider.reset(provider, oobIdx, oobCount);
                    double[] sub = frame.exactSub(oobCount);
                    filler.m_207362_(sub, frame.indexedProvider);
                    for (int k = 0; k < oobCount; k++) {
                        array[oobIdx[k]] = sub[k];
                    }
                } else if (oobCount > 0) {
                    for (int k = 0; k < oobCount; k++) {
                        int i = oobIdx[k];
                        array[i] = filler.m_207386_(provider.m_207263_(i));
                    }
                }
                return true;
            } finally {
                releaseFrame();
            }
        } catch (Throwable failure) {
            trip("BatchNoiseCompat.tryFillFlatCacheArray", failure);
            return false;
        }
    }

    /**
     * Protects {@code NoiseChunk$CacheOnce.fillArray(double[], ContextProvider)} when invoked via
     * {@link IndexedContextProvider} or {@link FlatGridContextProvider}.
     *
     * <p>Vanilla {@code CacheOnce} caches {@code lastArray} keyed only on
     * {@code chunk.arrayInterpolationCounter}, assuming full slice/cell arrays. On indexed subsets
     * we either gather directly from a valid full {@code lastArray} (O(n) hit) or evaluate
     * {@code inner.fillArray} without mutating {@code lastArray}; on {@link FlatGridContextProvider}
     * we delegate directly so constructor-time 25-point flat grids never pollute {@code lastArray}.
     */
    public static boolean tryFillCacheOnce(NoiseChunk chunk, DensityFunction inner,
                                           long lastArrayCounter, double[] lastArray,
                                           double[] array, DensityFunction.ContextProvider provider) {
        if (array == null || provider == null || inner == null) {
            return false;
        }
        if (provider instanceof IndexedContextProvider idx) {
            if (isSameNoiseChunkProvider(idx.root, chunk)
                    && lastArray != null
                    && chunk instanceof NoiseChunkAccess access
                    && lastArrayCounter == access.stannum$arrayInterpolationCounter()
                    && idx.minIndex >= 0
                    && idx.maxIndex < lastArray.length) {
                int n = array.length;
                int[] indices = idx.indices;
                for (int k = 0; k < n; k++) {
                    array[k] = lastArray[indices[k]];
                }
                return true;
            }
            inner.m_207362_(array, idx);
            return true;
        }
        if (provider instanceof FlatGridContextProvider || provider instanceof Quart3DGridContextProvider) {
            inner.m_207362_(array, provider);
            return true;
        }
        return false;
    }

    /**
     * Batch {@code NoiseChunk$CacheAllInCell.fillArray(double[], ContextProvider)}.
     * When the root provider belongs to {@code chunk} (cell or slice fill), returns {@code false}
     * so vanilla performs its O(1) cell-cache lookup; for external providers (such as
     * {@link FlatGridContextProvider}), forwards straight to {@code filler.fillArray}.
     */
    public static boolean tryFillCacheAllInCell(NoiseChunk chunk, DensityFunction filler,
                                                double[] array, DensityFunction.ContextProvider provider) {
        if (!COMPOSITE_ENABLED || !isActive() || filler == null || array == null || provider == null
                || array.length < MIN_BATCH_POINTS) {
            return false;
        }
        DensityFunction.ContextProvider root =
                (provider instanceof IndexedContextProvider idx) ? idx.root : provider;
        if (isSameNoiseChunkProvider(root, chunk)) {
            return false;
        }
        filler.m_207362_(array, provider);
        return true;
    }

    private static boolean isSameNoiseChunkProvider(DensityFunction.ContextProvider provider, NoiseChunk chunk) {
        if (provider == null || chunk == null) {
            return false;
        }
        if (provider == chunk) {
            return true;
        }
        return provider instanceof SliceProviderAccess slice && slice.stannum$noiseChunk() == chunk;
    }

    private static boolean tryFillNoiseQuart3D(NormalNoisePlan plan, double xzScale, double yScale,
                                               double[] array, Quart3DGridContextProvider q3d) {
        double x0 = (double) q3d.firstBlockX * xzScale;
        double z0 = (double) q3d.firstBlockZ * xzScale;
        double dxz = (double) q3d.step * xzScale;
        if (yScale == 0.0D && q3d.ny > 1) {
            if (plan.evalGrid(x0, dxz, q3d.nx, 0.0D, 0.0D, 1, z0, dxz, q3d.nz,
                    NativeNoiseBatch.ORDER_YXZ, array, 0)) {
                broadcastSliceInPlace(array, q3d.nx * q3d.nz, q3d.ny);
                return true;
            }
            return false;
        }
        double y0 = (double) q3d.firstBlockY * yScale;
        double dy = (double) q3d.step * yScale;
        return plan.evalGrid(x0, dxz, q3d.nx, y0, dy, q3d.ny, z0, dxz, q3d.nz,
                NativeNoiseBatch.ORDER_YXZ, array, 0);
    }

    private static boolean tryFillShiftedNoiseQuart3D(
            DensityFunction shiftX, DensityFunction shiftY, DensityFunction shiftZ,
            double xzScale, DensityFunction.NoiseHolder holder, NormalNoisePlan plan,
            double[] array, Quart3DGridContextProvider q3d) {
        if (!isYIndependent(shiftX) || !isYIndependent(shiftY) || !isYIndependent(shiftZ)) {
            return false;
        }
        int sliceLen = q3d.nx * q3d.nz;
        ScratchFrame sliceFrame = acquireFrame(sliceLen);
        if (sliceFrame == null) {
            return false;
        }
        try {
            double[] sliceOut = sliceFrame.exactFlat(sliceLen);
            Quart3DGridContextProvider sliceProvider = sliceFrame.quartSliceProvider;
            sliceProvider.reset(q3d.firstBlockX, 0, q3d.firstBlockZ, q3d.step, q3d.nx, 1, q3d.nz);
            double[] sx = null;
            double[] sy = null;
            double[] sz = null;
            if (!isZeroConstant(shiftX)) {
                sx = sliceFrame.exactShiftX(sliceLen);
                shiftX.m_207362_(sx, sliceProvider);
            }
            if (!isZeroConstant(shiftY)) {
                sy = sliceFrame.exactShiftY(sliceLen);
                shiftY.m_207362_(sy, sliceProvider);
            }
            if (!isZeroConstant(shiftZ)) {
                sz = sliceFrame.exactShiftZ(sliceLen);
                shiftZ.m_207362_(sz, sliceProvider);
            }
            double[] xs = sliceFrame.xs;
            double[] ys = sliceFrame.ys;
            double[] zs = sliceFrame.zs;
            fillScaledCoords(sliceProvider, sliceLen, xzScale, 0.0D, xs, ys, zs);
            if (sx != null) {
                for (int i = 0; i < sliceLen; i++) {
                    xs[i] += sx[i];
                }
            }
            if (sy != null) {
                for (int i = 0; i < sliceLen; i++) {
                    ys[i] += sy[i];
                }
            }
            if (sz != null) {
                for (int i = 0; i < sliceLen; i++) {
                    zs[i] += sz[i];
                }
            }
            if (!plan.evalCoords(xs, ys, zs, sliceOut, sliceLen, sliceFrame)) {
                for (int i = 0; i < sliceLen; i++) {
                    sliceOut[i] = holder.m_224006_(xs[i], ys[i], zs[i]);
                }
            }
            System.arraycopy(sliceOut, 0, array, 0, sliceLen);
            broadcastSliceInPlace(array, sliceLen, q3d.ny);
            return true;
        } finally {
            releaseFrame();
        }
    }

    private static boolean tryFillShiftQuart3D(int kind, NormalNoisePlan plan,
                                               double[] array, Quart3DGridContextProvider q3d) {
        double bx0 = (double) q3d.firstBlockX * 0.25D;
        double bz0 = (double) q3d.firstBlockZ * 0.25D;
        double step = (double) q3d.step * 0.25D;
        if (kind != 2) {
            int sliceLen = q3d.nx * q3d.nz;
            boolean ok;
            if (kind == 1) {
                ok = plan.evalGrid(bz0, step, q3d.nz, bx0, step, q3d.nx, 0.0D, 0.0D, 1,
                        NativeNoiseBatch.ORDER_YXZ, array, 0);
            } else {
                ok = plan.evalGrid(bx0, step, q3d.nx, 0.0D, 0.0D, 1, bz0, step, q3d.nz,
                        NativeNoiseBatch.ORDER_YXZ, array, 0);
            }
            if (ok) {
                scaleArrayInPlace(array, sliceLen, 4.0D);
                if (q3d.ny > 1) {
                    broadcastSliceInPlace(array, sliceLen, q3d.ny);
                }
                return true;
            }
            return false;
        }
        double by0 = (double) q3d.firstBlockY * 0.25D;
        if (plan.evalGrid(bx0, step, q3d.nx, by0, step, q3d.ny, bz0, step, q3d.nz,
                NativeNoiseBatch.ORDER_YXZ, array, 0)) {
            scaleArrayInPlace(array, array.length, 4.0D);
            return true;
        }
        return false;
    }

    private static boolean tryFillSplineQuart3D(PrecomputedSplinePlan plan,
                                                double[] array, Quart3DGridContextProvider q3d) {
        int sliceLen = q3d.nx * q3d.nz;
        ScratchFrame sliceFrame = acquireFrame(sliceLen);
        if (sliceFrame == null) {
            return false;
        }
        try {
            Quart3DGridContextProvider sliceProvider = sliceFrame.quartSliceProvider;
            sliceProvider.reset(q3d.firstBlockX, 0, q3d.firstBlockZ, q3d.step, q3d.nx, 1, q3d.nz);
            if (!plan.fill(sliceFrame, sliceProvider, array, sliceLen)) {
                return false;
            }
            broadcastSliceInPlace(array, sliceLen, q3d.ny);
            return true;
        } finally {
            releaseFrame();
        }
    }

    private static boolean tryFillFlatCacheQuart3D(int firstX, int firstZ, int len, double[][] values,
                                                   DensityFunction filler, double[] array,
                                                   Quart3DGridContextProvider q3d) {
        int sliceLen = q3d.nx * q3d.nz;
        int qxMin = QuartPos.m_175400_(q3d.firstBlockX) - firstX;
        int qxMax = QuartPos.m_175400_(q3d.firstBlockX + (q3d.nx - 1) * q3d.step) - firstX;
        int qzMin = QuartPos.m_175400_(q3d.firstBlockZ) - firstZ;
        int qzMax = QuartPos.m_175400_(q3d.firstBlockZ + (q3d.nz - 1) * q3d.step) - firstZ;
        if (qxMin >= 0 && qzMin >= 0 && qxMax < len && qzMax < len) {
            int idx = 0;
            for (int gx = 0; gx < q3d.nx; gx++) {
                double[] col = values[QuartPos.m_175400_(q3d.firstBlockX + gx * q3d.step) - firstX];
                for (int gz = 0; gz < q3d.nz; gz++) {
                    array[idx++] = col[QuartPos.m_175400_(q3d.firstBlockZ + gz * q3d.step) - firstZ];
                }
            }
            if (q3d.ny > 1) {
                broadcastSliceInPlace(array, sliceLen, q3d.ny);
            }
            return true;
        }
        if (qxMax < 0 || qzMax < 0 || qxMin >= len || qzMin >= len) {
            filler.m_207362_(array, q3d);
            return true;
        }
        return false;
    }

    // ============================= COORDINATE EXTRACTION =============================

    // Mode constants returned by fill*Coords: 0 = general (no chunk-tail commit needed), 1 = slice, 2 = cell, 3 = flat.
    private static final int MODE_GENERAL = 0;
    private static final int MODE_SLICE = 1;
    private static final int MODE_CELL = 2;
    private static final int MODE_FLAT = 3;

    private static void fillRawIntCoords(DensityFunction.ContextProvider provider, int n,
                                         int[] ix, int[] iy, int[] iz) {
        if (provider instanceof IndexedContextProvider indexed) {
            fillIndexedRawIntCoords(indexed, n, ix, iy, iz);
            return;
        }
        if (provider instanceof SliceProviderAccess sliceAccess) {
            NoiseChunk raw = sliceAccess.stannum$noiseChunk();
            if (raw instanceof NoiseChunkAccess chunk && n == chunk.stannum$cellCountY() + 1) {
                int bx = chunk.stannum$cellStartBlockX() + chunk.stannum$inCellX();
                int bz = chunk.stannum$cellStartBlockZ() + chunk.stannum$inCellZ();
                int minY = chunk.stannum$cellNoiseMinY();
                int ch = chunk.stannum$cellHeight();
                for (int i = 0; i < n; i++) {
                    ix[i] = bx;
                    iy[i] = (i + minY) * ch;
                    iz[i] = bz;
                }
                return;
            }
        }
        if (provider instanceof NoiseChunkAccess chunk) {
            int cw = chunk.stannum$cellWidth();
            int ch = chunk.stannum$cellHeight();
            if (cw > 0 && ch > 0 && n == ch * cw * cw) {
                int bx0 = chunk.stannum$cellStartBlockX();
                int by0 = chunk.stannum$cellStartBlockY();
                int bz0 = chunk.stannum$cellStartBlockZ();
                int idx = 0;
                for (int y = ch - 1; y >= 0; y--) {
                    int by = by0 + y;
                    for (int x = 0; x < cw; x++) {
                        int bx = bx0 + x;
                        for (int z = 0; z < cw; z++) {
                            ix[idx] = bx;
                            iy[idx] = by;
                            iz[idx] = bz0 + z;
                            idx++;
                        }
                    }
                }
                return;
            }
        }
        if (provider instanceof FlatGridContextProvider flat && n == flat.total) {
            int side = flat.side;
            int step = flat.step;
            int x0 = flat.firstBlockX;
            int z0 = flat.firstBlockZ;
            int idx = 0;
            for (int gx = 0; gx < side; gx++) {
                int bx = x0 + gx * step;
                for (int gz = 0; gz < side; gz++) {
                    ix[idx] = bx;
                    iy[idx] = 0;
                    iz[idx] = z0 + gz * step;
                    idx++;
                }
            }
            return;
        }
        if (provider instanceof Quart3DGridContextProvider q3d && n == q3d.total) {
            fillQuart3DRawIntCoords(q3d, ix, iy, iz);
            return;
        }
        for (int i = 0; i < n; i++) {
            DensityFunction.FunctionContext ctx = provider.m_207263_(i);
            ix[i] = ctx.m_207115_();
            iy[i] = ctx.m_207114_();
            iz[i] = ctx.m_207113_();
        }
    }

    private static void fillIndexedRawIntCoords(IndexedContextProvider indexed, int n,
                                                int[] ix, int[] iy, int[] iz) {
        DensityFunction.ContextProvider root = indexed.root;
        int[] indices = indexed.indices;
        if (root instanceof SliceProviderAccess sliceAccess
                && sliceAccess.stannum$noiseChunk() instanceof NoiseChunkAccess chunk) {
            int bx = chunk.stannum$cellStartBlockX() + chunk.stannum$inCellX();
            int bz = chunk.stannum$cellStartBlockZ() + chunk.stannum$inCellZ();
            int minY = chunk.stannum$cellNoiseMinY();
            int ch = chunk.stannum$cellHeight();
            for (int k = 0; k < n; k++) {
                ix[k] = bx;
                iy[k] = (indices[k] + minY) * ch;
                iz[k] = bz;
            }
            return;
        }
        if (root instanceof NoiseChunkAccess chunk) {
            int cw = chunk.stannum$cellWidth();
            int ch = chunk.stannum$cellHeight();
            if (cw > 0 && ch > 0) {
                int bx0 = chunk.stannum$cellStartBlockX();
                int by0 = chunk.stannum$cellStartBlockY();
                int bz0 = chunk.stannum$cellStartBlockZ();
                int chMinus1 = ch - 1;
                for (int k = 0; k < n; k++) {
                    int idx = indices[k];
                    int inZ = idx % cw;
                    int t = idx / cw;
                    int inX = t % cw;
                    int inY = chMinus1 - (t / cw);
                    ix[k] = bx0 + inX;
                    iy[k] = by0 + inY;
                    iz[k] = bz0 + inZ;
                }
                return;
            }
        }
        if (root instanceof FlatGridContextProvider flat && flat.side > 0) {
            int side = flat.side;
            int step = flat.step;
            int x0 = flat.firstBlockX;
            int z0 = flat.firstBlockZ;
            for (int k = 0; k < n; k++) {
                int idx = indices[k];
                int gx = idx / side;
                int gz = idx - gx * side;
                ix[k] = x0 + gx * step;
                iy[k] = 0;
                iz[k] = z0 + gz * step;
            }
            return;
        }
        if (root instanceof Quart3DGridContextProvider q3d && q3d.nx > 0 && q3d.nz > 0) {
            fillQuart3DIndexedRawIntCoords(q3d, indices, n, ix, iy, iz);
            return;
        }
        for (int k = 0; k < n; k++) {
            DensityFunction.FunctionContext ctx = root.m_207263_(indices[k]);
            ix[k] = ctx.m_207115_();
            iy[k] = ctx.m_207114_();
            iz[k] = ctx.m_207113_();
        }
    }

    private static int fillScaledCoords(DensityFunction.ContextProvider provider, int n,
                                        double xzScale, double yScale,
                                        double[] xs, double[] ys, double[] zs) {
        if (provider instanceof IndexedContextProvider indexed) {
            DensityFunction.ContextProvider root = indexed.root;
            int[] indices = indexed.indices;
            if (root instanceof SliceProviderAccess sliceAccess
                    && sliceAccess.stannum$noiseChunk() instanceof NoiseChunkAccess chunk) {
                double sx = (double) (chunk.stannum$cellStartBlockX() + chunk.stannum$inCellX()) * xzScale;
                double sz = (double) (chunk.stannum$cellStartBlockZ() + chunk.stannum$inCellZ()) * xzScale;
                int minY = chunk.stannum$cellNoiseMinY();
                int ch = chunk.stannum$cellHeight();
                for (int k = 0; k < n; k++) {
                    xs[k] = sx;
                    ys[k] = (double) ((indices[k] + minY) * ch) * yScale;
                    zs[k] = sz;
                }
                return MODE_GENERAL;
            }
            if (root instanceof NoiseChunkAccess chunk) {
                int cw = chunk.stannum$cellWidth();
                int ch = chunk.stannum$cellHeight();
                if (cw > 0 && ch > 0) {
                    int bx0 = chunk.stannum$cellStartBlockX();
                    int by0 = chunk.stannum$cellStartBlockY();
                    int bz0 = chunk.stannum$cellStartBlockZ();
                    int chMinus1 = ch - 1;
                    for (int k = 0; k < n; k++) {
                        int idx = indices[k];
                        int inZ = idx % cw;
                        int t = idx / cw;
                        int inX = t % cw;
                        int inY = chMinus1 - (t / cw);
                        xs[k] = (double) (bx0 + inX) * xzScale;
                        ys[k] = (double) (by0 + inY) * yScale;
                        zs[k] = (double) (bz0 + inZ) * xzScale;
                    }
                    return MODE_GENERAL;
                }
            }
            if (root instanceof FlatGridContextProvider flat && flat.side > 0) {
                int side = flat.side;
                int step = flat.step;
                int x0 = flat.firstBlockX;
                int z0 = flat.firstBlockZ;
                for (int k = 0; k < n; k++) {
                    int idx = indices[k];
                    int gx = idx / side;
                    int gz = idx - gx * side;
                    xs[k] = (double) (x0 + gx * step) * xzScale;
                    ys[k] = 0.0D;
                    zs[k] = (double) (z0 + gz * step) * xzScale;
                }
                return MODE_GENERAL;
            }
            if (root instanceof Quart3DGridContextProvider q3d && q3d.nx > 0 && q3d.nz > 0) {
                fillQuart3DIndexedScaledCoords(q3d, indices, n, xzScale, yScale, xs, ys, zs);
                return MODE_GENERAL;
            }
            for (int k = 0; k < n; k++) {
                DensityFunction.FunctionContext ctx = root.m_207263_(indices[k]);
                xs[k] = (double) ctx.m_207115_() * xzScale;
                ys[k] = (double) ctx.m_207114_() * yScale;
                zs[k] = (double) ctx.m_207113_() * xzScale;
            }
            return MODE_GENERAL;
        }
        if (provider instanceof SliceProviderAccess sliceAccess) {
            NoiseChunk raw = sliceAccess.stannum$noiseChunk();
            if (raw instanceof NoiseChunkAccess chunk && n == chunk.stannum$cellCountY() + 1) {
                double sx = (double) (chunk.stannum$cellStartBlockX() + chunk.stannum$inCellX()) * xzScale;
                double sz = (double) (chunk.stannum$cellStartBlockZ() + chunk.stannum$inCellZ()) * xzScale;
                int minY = chunk.stannum$cellNoiseMinY();
                int ch = chunk.stannum$cellHeight();
                for (int i = 0; i < n; i++) {
                    xs[i] = sx;
                    ys[i] = (double) ((i + minY) * ch) * yScale;
                    zs[i] = sz;
                }
                return MODE_SLICE;
            }
        }
        if (provider instanceof NoiseChunkAccess chunk) {
            int cw = chunk.stannum$cellWidth();
            int ch = chunk.stannum$cellHeight();
            if (cw > 0 && ch > 0 && n == ch * cw * cw) {
                int bx0 = chunk.stannum$cellStartBlockX();
                int by0 = chunk.stannum$cellStartBlockY();
                int bz0 = chunk.stannum$cellStartBlockZ();
                int idx = 0;
                for (int y = ch - 1; y >= 0; y--) {
                    double sy = (double) (by0 + y) * yScale;
                    for (int x = 0; x < cw; x++) {
                        double sx = (double) (bx0 + x) * xzScale;
                        for (int z = 0; z < cw; z++) {
                            xs[idx] = sx;
                            ys[idx] = sy;
                            zs[idx] = (double) (bz0 + z) * xzScale;
                            idx++;
                        }
                    }
                }
                return MODE_CELL;
            }
        }
        if (provider instanceof FlatGridContextProvider flat && n == flat.total) {
            int side = flat.side;
            int step = flat.step;
            int x0 = flat.firstBlockX;
            int z0 = flat.firstBlockZ;
            int idx = 0;
            for (int ix = 0; ix < side; ix++) {
                double sx = (double) (x0 + ix * step) * xzScale;
                for (int iz = 0; iz < side; iz++) {
                    xs[idx] = sx;
                    ys[idx] = 0.0D;
                    zs[idx] = (double) (z0 + iz * step) * xzScale;
                    idx++;
                }
            }
            return MODE_FLAT;
        }
        if (provider instanceof Quart3DGridContextProvider q3d && n == q3d.total) {
            fillQuart3DScaledCoords(q3d, xzScale, yScale, xs, ys, zs);
            return MODE_FLAT;
        }
        for (int i = 0; i < n; i++) {
            DensityFunction.FunctionContext ctx = provider.m_207263_(i);
            xs[i] = (double) ctx.m_207115_() * xzScale;
            ys[i] = (double) ctx.m_207114_() * yScale;
            zs[i] = (double) ctx.m_207113_() * xzScale;
        }
        return MODE_GENERAL;
    }

    private static int fillShiftCoords(int kind, DensityFunction.ContextProvider provider, int n,
                                       double[] xs, double[] ys, double[] zs) {
        if (provider instanceof IndexedContextProvider indexed) {
            DensityFunction.ContextProvider root = indexed.root;
            int[] indices = indexed.indices;
            if (root instanceof SliceProviderAccess sliceAccess
                    && sliceAccess.stannum$noiseChunk() instanceof NoiseChunkAccess chunk) {
                double bx = (double) (chunk.stannum$cellStartBlockX() + chunk.stannum$inCellX()) * 0.25D;
                double bz = (double) (chunk.stannum$cellStartBlockZ() + chunk.stannum$inCellZ()) * 0.25D;
                int minY = chunk.stannum$cellNoiseMinY();
                int ch = chunk.stannum$cellHeight();
                for (int k = 0; k < n; k++) {
                    double by = (double) ((indices[k] + minY) * ch) * 0.25D;
                    assignShiftPoint(kind, k, bx, by, bz, xs, ys, zs);
                }
                return MODE_GENERAL;
            }
            if (root instanceof NoiseChunkAccess chunk) {
                int cw = chunk.stannum$cellWidth();
                int ch = chunk.stannum$cellHeight();
                if (cw > 0 && ch > 0) {
                    int bx0 = chunk.stannum$cellStartBlockX();
                    int by0 = chunk.stannum$cellStartBlockY();
                    int bz0 = chunk.stannum$cellStartBlockZ();
                    int chMinus1 = ch - 1;
                    for (int k = 0; k < n; k++) {
                        int idx = indices[k];
                        int inZ = idx % cw;
                        int t = idx / cw;
                        int inX = t % cw;
                        int inY = chMinus1 - (t / cw);
                        assignShiftPoint(kind, k,
                                (double) (bx0 + inX) * 0.25D,
                                (double) (by0 + inY) * 0.25D,
                                (double) (bz0 + inZ) * 0.25D,
                                xs, ys, zs);
                    }
                    return MODE_GENERAL;
                }
            }
            if (root instanceof FlatGridContextProvider flat && flat.side > 0) {
                int side = flat.side;
                int step = flat.step;
                int x0 = flat.firstBlockX;
                int z0 = flat.firstBlockZ;
                for (int k = 0; k < n; k++) {
                    int idx = indices[k];
                    int gx = idx / side;
                    int gz = idx - gx * side;
                    assignShiftPoint(kind, k,
                            (double) (x0 + gx * step) * 0.25D,
                            0.0D,
                            (double) (z0 + gz * step) * 0.25D,
                            xs, ys, zs);
                }
                return MODE_GENERAL;
            }
            if (root instanceof Quart3DGridContextProvider q3d && q3d.nx > 0 && q3d.nz > 0) {
                fillQuart3DIndexedShiftCoords(kind, q3d, indices, n, xs, ys, zs);
                return MODE_GENERAL;
            }
            for (int k = 0; k < n; k++) {
                DensityFunction.FunctionContext ctx = root.m_207263_(indices[k]);
                assignShiftPoint(kind, k,
                        (double) ctx.m_207115_() * 0.25D,
                        (double) ctx.m_207114_() * 0.25D,
                        (double) ctx.m_207113_() * 0.25D,
                        xs, ys, zs);
            }
            return MODE_GENERAL;
        }
        if (provider instanceof SliceProviderAccess sliceAccess) {
            NoiseChunk raw = sliceAccess.stannum$noiseChunk();
            if (raw instanceof NoiseChunkAccess chunk && n == chunk.stannum$cellCountY() + 1) {
                double bx = (double) (chunk.stannum$cellStartBlockX() + chunk.stannum$inCellX()) * 0.25D;
                double bz = (double) (chunk.stannum$cellStartBlockZ() + chunk.stannum$inCellZ()) * 0.25D;
                int minY = chunk.stannum$cellNoiseMinY();
                int ch = chunk.stannum$cellHeight();
                for (int i = 0; i < n; i++) {
                    double by = (double) ((i + minY) * ch) * 0.25D;
                    assignShiftPoint(kind, i, bx, by, bz, xs, ys, zs);
                }
                return MODE_SLICE;
            }
        }
        if (provider instanceof NoiseChunkAccess chunk) {
            int cw = chunk.stannum$cellWidth();
            int ch = chunk.stannum$cellHeight();
            if (cw > 0 && ch > 0 && n == ch * cw * cw) {
                int bx0 = chunk.stannum$cellStartBlockX();
                int by0 = chunk.stannum$cellStartBlockY();
                int bz0 = chunk.stannum$cellStartBlockZ();
                int idx = 0;
                for (int y = ch - 1; y >= 0; y--) {
                    double by = (double) (by0 + y) * 0.25D;
                    for (int x = 0; x < cw; x++) {
                        double bx = (double) (bx0 + x) * 0.25D;
                        for (int z = 0; z < cw; z++) {
                            double bz = (double) (bz0 + z) * 0.25D;
                            assignShiftPoint(kind, idx++, bx, by, bz, xs, ys, zs);
                        }
                    }
                }
                return MODE_CELL;
            }
        }
        if (provider instanceof FlatGridContextProvider flat && n == flat.total) {
            int side = flat.side;
            int step = flat.step;
            int x0 = flat.firstBlockX;
            int z0 = flat.firstBlockZ;
            int idx = 0;
            for (int ix = 0; ix < side; ix++) {
                double bx = (double) (x0 + ix * step) * 0.25D;
                for (int iz = 0; iz < side; iz++) {
                    double bz = (double) (z0 + iz * step) * 0.25D;
                    assignShiftPoint(kind, idx++, bx, 0.0D, bz, xs, ys, zs);
                }
            }
            return MODE_FLAT;
        }
        if (provider instanceof Quart3DGridContextProvider q3d && n == q3d.total) {
            fillQuart3DShiftCoords(kind, q3d, xs, ys, zs);
            return MODE_FLAT;
        }
        for (int i = 0; i < n; i++) {
            DensityFunction.FunctionContext ctx = provider.m_207263_(i);
            double bx = (double) ctx.m_207115_() * 0.25D;
            double by = (double) ctx.m_207114_() * 0.25D;
            double bz = (double) ctx.m_207113_() * 0.25D;
            assignShiftPoint(kind, i, bx, by, bz, xs, ys, zs);
        }
        return MODE_GENERAL;
    }

    private static void assignShiftPoint(int kind, int i, double bx, double by, double bz,
                                         double[] xs, double[] ys, double[] zs) {
        if (kind == 0) {
            xs[i] = bx;
            ys[i] = 0.0D;
            zs[i] = bz;
        } else if (kind == 1) {
            xs[i] = bz;
            ys[i] = bx;
            zs[i] = 0.0D;
        } else {
            xs[i] = bx;
            ys[i] = by;
            zs[i] = bz;
        }
    }

    private static int fillRawIntCoordsToDouble(DensityFunction.ContextProvider provider, int n,
                                                double[] xs, double[] ys, double[] zs) {
        if (provider instanceof IndexedContextProvider) {
            return fillScaledCoords(provider, n, 1.0D, 1.0D, xs, ys, zs);
        }
        if (provider instanceof SliceProviderAccess sliceAccess) {
            NoiseChunk raw = sliceAccess.stannum$noiseChunk();
            if (raw instanceof NoiseChunkAccess chunk && n == chunk.stannum$cellCountY() + 1) {
                double bx = chunk.stannum$cellStartBlockX() + chunk.stannum$inCellX();
                double bz = chunk.stannum$cellStartBlockZ() + chunk.stannum$inCellZ();
                int minY = chunk.stannum$cellNoiseMinY();
                int ch = chunk.stannum$cellHeight();
                for (int i = 0; i < n; i++) {
                    xs[i] = bx;
                    ys[i] = (i + minY) * ch;
                    zs[i] = bz;
                }
                return MODE_SLICE;
            }
        }
        if (provider instanceof NoiseChunkAccess chunk) {
            int cw = chunk.stannum$cellWidth();
            int ch = chunk.stannum$cellHeight();
            if (cw > 0 && ch > 0 && n == ch * cw * cw) {
                int bx0 = chunk.stannum$cellStartBlockX();
                int by0 = chunk.stannum$cellStartBlockY();
                int bz0 = chunk.stannum$cellStartBlockZ();
                int idx = 0;
                for (int y = ch - 1; y >= 0; y--) {
                    double by = by0 + y;
                    for (int x = 0; x < cw; x++) {
                        double bx = bx0 + x;
                        for (int z = 0; z < cw; z++) {
                            xs[idx] = bx;
                            ys[idx] = by;
                            zs[idx] = bz0 + z;
                            idx++;
                        }
                    }
                }
                return MODE_CELL;
            }
        }
        if (provider instanceof FlatGridContextProvider flat && n == flat.total) {
            int side = flat.side;
            int step = flat.step;
            int x0 = flat.firstBlockX;
            int z0 = flat.firstBlockZ;
            int idx = 0;
            for (int ix = 0; ix < side; ix++) {
                double bx = x0 + ix * step;
                for (int iz = 0; iz < side; iz++) {
                    xs[idx] = bx;
                    ys[idx] = 0.0D;
                    zs[idx] = z0 + iz * step;
                    idx++;
                }
            }
            return MODE_FLAT;
        }
        if (provider instanceof Quart3DGridContextProvider q3d && n == q3d.total) {
            fillQuart3DScaledCoords(q3d, 1.0D, 1.0D, xs, ys, zs);
            return MODE_FLAT;
        }
        for (int i = 0; i < n; i++) {
            DensityFunction.FunctionContext ctx = provider.m_207263_(i);
            xs[i] = ctx.m_207115_();
            ys[i] = ctx.m_207114_();
            zs[i] = ctx.m_207113_();
        }
        return MODE_GENERAL;
    }

    private static void fillQuart3DRawIntCoords(Quart3DGridContextProvider q3d,
                                                int[] ix, int[] iy, int[] iz) {
        int nx = q3d.nx;
        int ny = q3d.ny;
        int nz = q3d.nz;
        int step = q3d.step;
        int x0 = q3d.firstBlockX;
        int y0 = q3d.firstBlockY;
        int z0 = q3d.firstBlockZ;
        int idx = 0;
        for (int gy = 0; gy < ny; gy++) {
            int by = y0 + gy * step;
            for (int gx = 0; gx < nx; gx++) {
                int bx = x0 + gx * step;
                for (int gz = 0; gz < nz; gz++) {
                    ix[idx] = bx;
                    iy[idx] = by;
                    iz[idx] = z0 + gz * step;
                    idx++;
                }
            }
        }
    }

    private static void fillQuart3DIndexedRawIntCoords(Quart3DGridContextProvider q3d, int[] indices, int n,
                                                       int[] ix, int[] iy, int[] iz) {
        int nx = q3d.nx;
        int nz = q3d.nz;
        int step = q3d.step;
        int x0 = q3d.firstBlockX;
        int y0 = q3d.firstBlockY;
        int z0 = q3d.firstBlockZ;
        for (int k = 0; k < n; k++) {
            int idx = indices[k];
            int gz = idx % nz;
            int t = idx / nz;
            int gx = t % nx;
            int gy = t / nx;
            ix[k] = x0 + gx * step;
            iy[k] = y0 + gy * step;
            iz[k] = z0 + gz * step;
        }
    }

    private static void fillQuart3DScaledCoords(Quart3DGridContextProvider q3d,
                                                double xzScale, double yScale,
                                                double[] xs, double[] ys, double[] zs) {
        int nx = q3d.nx;
        int ny = q3d.ny;
        int nz = q3d.nz;
        int step = q3d.step;
        int x0 = q3d.firstBlockX;
        int y0 = q3d.firstBlockY;
        int z0 = q3d.firstBlockZ;
        int idx = 0;
        for (int gy = 0; gy < ny; gy++) {
            double sy = (double) (y0 + gy * step) * yScale;
            for (int gx = 0; gx < nx; gx++) {
                double sx = (double) (x0 + gx * step) * xzScale;
                for (int gz = 0; gz < nz; gz++) {
                    xs[idx] = sx;
                    ys[idx] = sy;
                    zs[idx] = (double) (z0 + gz * step) * xzScale;
                    idx++;
                }
            }
        }
    }

    private static void fillQuart3DIndexedScaledCoords(Quart3DGridContextProvider q3d, int[] indices, int n,
                                                       double xzScale, double yScale,
                                                       double[] xs, double[] ys, double[] zs) {
        int nx = q3d.nx;
        int nz = q3d.nz;
        int step = q3d.step;
        int x0 = q3d.firstBlockX;
        int y0 = q3d.firstBlockY;
        int z0 = q3d.firstBlockZ;
        for (int k = 0; k < n; k++) {
            int idx = indices[k];
            int gz = idx % nz;
            int t = idx / nz;
            int gx = t % nx;
            int gy = t / nx;
            xs[k] = (double) (x0 + gx * step) * xzScale;
            ys[k] = (double) (y0 + gy * step) * yScale;
            zs[k] = (double) (z0 + gz * step) * xzScale;
        }
    }

    private static void fillQuart3DShiftCoords(int kind, Quart3DGridContextProvider q3d,
                                               double[] xs, double[] ys, double[] zs) {
        int nx = q3d.nx;
        int ny = q3d.ny;
        int nz = q3d.nz;
        int step = q3d.step;
        int x0 = q3d.firstBlockX;
        int y0 = q3d.firstBlockY;
        int z0 = q3d.firstBlockZ;
        int idx = 0;
        for (int gy = 0; gy < ny; gy++) {
            double by = (double) (y0 + gy * step) * 0.25D;
            for (int gx = 0; gx < nx; gx++) {
                double bx = (double) (x0 + gx * step) * 0.25D;
                for (int gz = 0; gz < nz; gz++) {
                    double bz = (double) (z0 + gz * step) * 0.25D;
                    assignShiftPoint(kind, idx++, bx, by, bz, xs, ys, zs);
                }
            }
        }
    }

    private static void fillQuart3DIndexedShiftCoords(int kind, Quart3DGridContextProvider q3d,
                                                      int[] indices, int n,
                                                      double[] xs, double[] ys, double[] zs) {
        int nx = q3d.nx;
        int nz = q3d.nz;
        int step = q3d.step;
        int x0 = q3d.firstBlockX;
        int y0 = q3d.firstBlockY;
        int z0 = q3d.firstBlockZ;
        for (int k = 0; k < n; k++) {
            int idx = indices[k];
            int gz = idx % nz;
            int t = idx / nz;
            int gx = t % nx;
            int gy = t / nx;
            assignShiftPoint(kind, k,
                    (double) (x0 + gx * step) * 0.25D,
                    (double) (y0 + gy * step) * 0.25D,
                    (double) (z0 + gz * step) * 0.25D,
                    xs, ys, zs);
        }
    }

    private static void commitCoordMode(DensityFunction.ContextProvider provider, int mode, int n) {
        if (mode == MODE_SLICE) {
            NoiseChunkAccess chunk = (NoiseChunkAccess) ((SliceProviderAccess) provider).stannum$noiseChunk();
            int ch = chunk.stannum$cellHeight();
            int minY = chunk.stannum$cellNoiseMinY();
            chunk.stannum$finishSliceFill((n - 1 + minY) * ch, n, n - 1);
        } else if (mode == MODE_CELL) {
            NoiseChunkAccess chunk = (NoiseChunkAccess) provider;
            int cw = chunk.stannum$cellWidth();
            chunk.stannum$finishCellFill(cw - 1, cw - 1, n);
        }
    }

    private static void scaleArrayInPlace(double[] array, int n, double factor) {
        for (int i = 0; i < n; i++) {
            array[i] *= factor;
        }
    }

    private static void broadcastSliceInPlace(double[] array, int sliceLen, int ny) {
        int total = sliceLen * ny;
        int filled = sliceLen;
        while (filled < total) {
            int copy = Math.min(filled, total - filled);
            System.arraycopy(array, 0, array, filled, copy);
            filled += copy;
        }
    }

    public static boolean isConstantFunction(DensityFunction fn) {
        return fn != null && CONSTANT_CLASS != null && fn.getClass() == CONSTANT_CLASS;
    }

    /**
     * Decomposes an {@code Ap2(ADD, arg1, arg2)} node (such as Overworld {@code depth = YClampedGradient + OffsetSpline})
     * when one operand is mathematically Y-independent and the other is 3D.
     *
     * @param outArgs 2-element scratch receiving {@code [arg1, arg2]} when non-zero is returned
     * @return {@code 1} if {@code arg1} is Y-independent, {@code 2} if {@code arg2} is Y-independent, else {@code 0}
     */
    static int tryDecomposeAddWith2DOperand(DensityFunction fn, DensityFunction[] outArgs) {
        if (fn == null || fn.getClass() != AP2_CLASS
                || AP2_TYPE == null || AP2_ARG1 == null || AP2_ARG2 == null) {
            return 0;
        }
        try {
            Object type = AP2_TYPE.get(fn);
            if (!(type instanceof Enum<?> e) || e.ordinal() != 0) { // ADD == 0
                return 0;
            }
            DensityFunction arg1 = (DensityFunction) AP2_ARG1.get(fn);
            DensityFunction arg2 = (DensityFunction) AP2_ARG2.get(fn);
            if (arg1 == null || arg2 == null) {
                return 0;
            }
            if (isYIndependent(arg2)) {
                outArgs[0] = arg1;
                outArgs[1] = arg2;
                return 2;
            }
            if (isYIndependent(arg1)) {
                outArgs[0] = arg1;
                outArgs[1] = arg2;
                return 1;
            }
            return 0;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    /**
     * Proves whether {@code fn.compute(ctx)} is mathematically independent of {@code ctx.blockY()}.
     * Returns {@code false} for any unknown, modded, 3D, or overly deep function tree so 2D collapse
     * and 2D miss memoization remain 100% bit-exact for every vanilla and modded dimension.
     */
    public static boolean isYIndependent(DensityFunction fn) {
        return isYIndependent(fn, 0);
    }

    private static boolean isYIndependent(DensityFunction fn, int depth) {
        if (fn == null || depth > MAX_Y_INDEP_DEPTH) {
            return false;
        }
        Class<?> cls = fn.getClass();
        if (cls == CONSTANT_CLASS
                || cls == SHIFT_A_CLASS
                || cls == SHIFT_B_CLASS
                || cls == BLEND_ALPHA_CLASS
                || cls == BLEND_OFFSET_CLASS
                || cls == NOISE_CHUNK_BLEND_ALPHA_CLASS
                || cls == NOISE_CHUNK_BLEND_OFFSET_CLASS) {
            return true;
        }
        if (cls == NOISE_CLASS && NOISE_Y_SCALE != null) {
            try {
                return NOISE_Y_SCALE.getDouble(fn) == 0.0D;
            } catch (Throwable ignored) {
                return false;
            }
        }
        if (cls == SHIFTED_NOISE_CLASS && SHIFTED_Y_SCALE != null
                && SHIFTED_X != null && SHIFTED_Y != null && SHIFTED_Z != null) {
            try {
                return SHIFTED_Y_SCALE.getDouble(fn) == 0.0D
                        && isYIndependent((DensityFunction) SHIFTED_X.get(fn), depth + 1)
                        && isYIndependent((DensityFunction) SHIFTED_Y.get(fn), depth + 1)
                        && isYIndependent((DensityFunction) SHIFTED_Z.get(fn), depth + 1);
            } catch (Throwable ignored) {
                return false;
            }
        }
        if (fn instanceof DensityFunctions.MarkerOrMarked marker) {
            Enum<?> type = marker.m_207136_();
            return type != null
                    && !"Interpolated".equals(type.name())
                    && isYIndependent(marker.m_207056_(), depth + 1);
        }
        if (fn instanceof DensityFunctions.HolderHolder hh) {
            Holder<DensityFunction> holder = hh.f_208636_();
            return holder != null && holder.m_203633_() && isYIndependent(holder.m_203334_(), depth + 1);
        }
        if (cls == MAPPED_CLASS && MAPPED_INPUT != null) {
            try {
                return isYIndependent((DensityFunction) MAPPED_INPUT.get(fn), depth + 1);
            } catch (Throwable ignored) {
                return false;
            }
        }
        if (cls == CLAMP_CLASS && CLAMP_INPUT != null) {
            try {
                return isYIndependent((DensityFunction) CLAMP_INPUT.get(fn), depth + 1);
            } catch (Throwable ignored) {
                return false;
            }
        }
        if (cls == MUL_OR_ADD_CLASS && MUL_OR_ADD_INPUT != null) {
            try {
                return isYIndependent((DensityFunction) MUL_OR_ADD_INPUT.get(fn), depth + 1);
            } catch (Throwable ignored) {
                return false;
            }
        }
        if (cls == AP2_CLASS && AP2_ARG1 != null && AP2_ARG2 != null) {
            try {
                return isYIndependent((DensityFunction) AP2_ARG1.get(fn), depth + 1)
                        && isYIndependent((DensityFunction) AP2_ARG2.get(fn), depth + 1);
            } catch (Throwable ignored) {
                return false;
            }
        }
        if (cls == RANGE_CHOICE_CLASS && RANGE_CHOICE_INPUT != null
                && RANGE_CHOICE_IN != null && RANGE_CHOICE_OUT != null) {
            try {
                return isYIndependent((DensityFunction) RANGE_CHOICE_INPUT.get(fn), depth + 1)
                        && isYIndependent((DensityFunction) RANGE_CHOICE_IN.get(fn), depth + 1)
                        && isYIndependent((DensityFunction) RANGE_CHOICE_OUT.get(fn), depth + 1);
            } catch (Throwable ignored) {
                return false;
            }
        }
        if (fn instanceof DensityFunctions.Spline spline) {
            PrecomputedSplinePlan plan = resolveSplinePlan(spline);
            if (plan == null) {
                return false;
            }
            return plan.isConstant || plan.allYIndependent;
        }
        return false;
    }

    /**
     * Initializes a bounded 64-slot 2-way LRU 2D miss cache for {@code NoiseChunk$FlatCache.m_207386_}
     * lazily on the first out-of-grid miss. Returns {@link Memo2D#BYPASS} if disabled or if {@code filler}
     * cannot be proven Y-independent.
     */
    public static Memo2D initMissMemo(DensityFunction filler) {
        if (!FLAT_CACHE_MISS_MEMO_ENABLED || filler == null || !isYIndependent(filler)) {
            return Memo2D.BYPASS;
        }
        return new Memo2D();
    }

    /**
     * Initializes a bounded 64-slot 2-way LRU 2D miss cache for {@code NoiseChunk$Cache2D.m_207386_}
     * lazily on the second distinct column (when the 1-slot L1 cache is first evicted), seeding the
     * previously cached {@code (prevPos, prevVal)} entry so alternating columns hit immediately.
     */
    public static Memo2D initMissMemoWithSeed(DensityFunction filler, long prevPos, double prevVal) {
        if (!FLAT_CACHE_MISS_MEMO_ENABLED || filler == null || !isYIndependent(filler)) {
            return Memo2D.BYPASS;
        }
        Memo2D memo = new Memo2D();
        memo.seed(prevPos, prevVal);
        return memo;
    }

    private static boolean isZeroConstant(DensityFunction fn) {
        if (fn == null || fn == ZERO_DENSITY) {
            return true;
        }
        return CONSTANT_CLASS != null
                && fn.getClass() == CONSTANT_CLASS
                && fn.m_207402_() == 0.0D
                && fn.m_207401_() == 0.0D;
    }

    // ============================= HANDLE & PLAN CACHES =============================

    private static NativeNoiseBatch.BlendedHandle resolveBlendedHandle(BlendedNoise noise) {
        BlendedEntry entry = lookup(BLENDED_CACHE, noise);
        if (entry != null) {
            return (entry.handle != null && entry.handle.isValid()) ? entry.handle : null;
        }
        drainHandleQueue();
        if (BLENDED_CACHE.size() >= MAX_HANDLE_CACHE) {
            return null;
        }
        NativeNoiseBatch.BlendedHandle created = NativeNoiseBatch.BlendedHandle.registerBlended(noise);
        if (created == null || !created.isValid()) {
            if (created != null) {
                created.close();
            }
            return null;
        }
        BlendedEntry fresh = new BlendedEntry(created);
        BlendedEntry existing = BLENDED_CACHE.putIfAbsent(new WeakIdentityKey(noise, HANDLE_QUEUE), fresh);
        if (existing != null) {
            created.close();
            return (existing.handle != null && existing.handle.isValid()) ? existing.handle : null;
        }
        return created;
    }

    private static NormalNoisePlan resolveNormalPlan(NormalNoise noise) {
        NormalNoisePlan cached = lookup(NORMAL_CACHE, noise);
        if (cached != null) {
            return cached.isValid() ? cached : null;
        }
        drainHandleQueue();
        if (NORMAL_CACHE.size() >= MAX_HANDLE_CACHE) {
            return null;
        }
        try {
            // ABI 8 primary path: single fused NormalNoiseHandle (1 AVX2 f64x4 pass & 1 JNI call).
            NativeNoiseBatch.NormalNoiseHandle fused = NativeNoiseBatch.NormalNoiseHandle.registerNormalNoise(noise);
            if (fused != null && fused.isValid()) {
                NormalNoisePlan plan = new NormalNoisePlan(fused);
                NormalNoisePlan existing = NORMAL_CACHE.putIfAbsent(new WeakIdentityKey(noise, HANDLE_QUEUE), plan);
                if (existing != null) {
                    fused.close();
                    return existing.isValid() ? existing : null;
                }
                return plan;
            }
            if (fused != null) {
                fused.close();
            }
            // Legacy ABI 7 fallback: two PerlinHandles.
            if (NORMAL_VALUE_FACTOR == null || NORMAL_FIRST == null || NORMAL_SECOND == null
                    || PERLIN_OCTAVES == null || PERLIN_AMPLITUDES == null
                    || PERLIN_VALUE_FACTOR == null || PERLIN_INPUT_FACTOR == null) {
                return null;
            }
            double valueFactor = NORMAL_VALUE_FACTOR.getDouble(noise);
            PerlinNoise first = (PerlinNoise) NORMAL_FIRST.get(noise);
            PerlinNoise second = (PerlinNoise) NORMAL_SECOND.get(noise);
            if (first == null || second == null) {
                NORMAL_CACHE.putIfAbsent(new WeakIdentityKey(noise, HANDLE_QUEUE), NormalNoisePlan.UNSUPPORTED);
                return null;
            }
            NativeNoiseBatch.PerlinHandle h1 = registerPerlinFromInstance(first);
            NativeNoiseBatch.PerlinHandle h2 = h1 != null ? registerPerlinFromInstance(second) : null;
            if (h1 == null || h2 == null) {
                if (h1 != null) {
                    h1.close();
                }
                if (h2 != null) {
                    h2.close();
                }
                return null;
            }
            NormalNoisePlan plan = new NormalNoisePlan(h1, h2, valueFactor);
            NormalNoisePlan existing = NORMAL_CACHE.putIfAbsent(new WeakIdentityKey(noise, HANDLE_QUEUE), plan);
            if (existing != null) {
                h1.close();
                h2.close();
                return existing.isValid() ? existing : null;
            }
            return plan;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static NativeNoiseBatch.PerlinHandle registerPerlinFromInstance(PerlinNoise perlin)
            throws IllegalAccessException {
        ImprovedNoise[] octaves = (ImprovedNoise[]) PERLIN_OCTAVES.get(perlin);
        DoubleList amplitudes = (DoubleList) PERLIN_AMPLITUDES.get(perlin);
        double lowestFreqInput = PERLIN_INPUT_FACTOR.getDouble(perlin);
        double lowestFreqValue = PERLIN_VALUE_FACTOR.getDouble(perlin);
        if (octaves == null || amplitudes == null) {
            return null;
        }
        NativeNoiseBatch.PerlinHandle handle = NativeNoiseBatch.PerlinHandle.registerPerlin(
                octaves, amplitudes, lowestFreqInput, lowestFreqValue);
        if (handle == null || !handle.isValid()) {
            if (handle != null) {
                handle.close();
            }
            return null;
        }
        return handle;
    }

    private static PrecomputedSplinePlan resolveSplinePlan(DensityFunctions.Spline spline) {
        PrecomputedSplinePlan cached = lookup(SPLINE_CACHE, spline);
        if (cached != null) {
            return cached.valid ? cached : null;
        }
        drainHandleQueue();
        if (SPLINE_CACHE.size() >= MAX_HANDLE_CACHE) {
            return null;
        }
        PrecomputedSplinePlan compiled = compileSplinePlan(spline.f_211702_());
        PrecomputedSplinePlan toStore = compiled != null ? compiled : PrecomputedSplinePlan.UNSUPPORTED;
        PrecomputedSplinePlan existing = SPLINE_CACHE.putIfAbsent(new WeakIdentityKey(spline, HANDLE_QUEUE), toStore);
        PrecomputedSplinePlan chosen = existing != null ? existing : toStore;
        return chosen.valid ? chosen : null;
    }

    private static PrecomputedSplinePlan compileSplinePlan(
            CubicSpline<DensityFunctions.Spline.Point, DensityFunctions.Spline.Coordinate> root) {
        if (root == null) {
            return null;
        }
        if (root instanceof CubicSpline.Constant<?, ?> c) {
            return new PrecomputedSplinePlan(c.f_184308_());
        }
        List<DensityFunction> unique = new ArrayList<>(4);
        CubicSpline<SplineCursor, ToFloatFunction<SplineCursor>> compiled =
                compileSplineNode(root, unique, 0);
        if (compiled == null || unique.isEmpty() || unique.size() > MAX_SPLINE_UNIQUE_COORDS) {
            return null;
        }
        return new PrecomputedSplinePlan(unique, compiled);
    }

    private static CubicSpline<SplineCursor, ToFloatFunction<SplineCursor>> compileSplineNode(
            CubicSpline<DensityFunctions.Spline.Point, DensityFunctions.Spline.Coordinate> node,
            List<DensityFunction> unique, int depth) {
        if (node == null || depth > MAX_SPLINE_DEPTH) {
            return null;
        }
        if (node instanceof CubicSpline.Constant<?, ?> c) {
            return new CubicSpline.Constant<>(c.f_184308_());
        }
        if (node instanceof CubicSpline.Multipoint<DensityFunctions.Spline.Point, DensityFunctions.Spline.Coordinate> mp) {
            DensityFunctions.Spline.Coordinate coord = mp.f_184319_();
            if (coord == null) {
                return null;
            }
            Holder<DensityFunction> holder = coord.f_224122_();
            if (holder == null || !holder.m_203633_()) {
                return null;
            }
            DensityFunction fn = holder.m_203334_();
            if (fn == null) {
                return null;
            }
            int slot = -1;
            for (int i = 0; i < unique.size(); i++) {
                if (unique.get(i) == fn) {
                    slot = i;
                    break;
                }
            }
            if (slot < 0) {
                if (unique.size() >= MAX_SPLINE_UNIQUE_COORDS) {
                    return null;
                }
                slot = unique.size();
                unique.add(fn);
            }
            List<CubicSpline<DensityFunctions.Spline.Point, DensityFunctions.Spline.Coordinate>> origValues =
                    mp.f_184321_();
            List<CubicSpline<SplineCursor, ToFloatFunction<SplineCursor>>> newValues =
                    new ArrayList<>(origValues.size());
            for (int i = 0; i < origValues.size(); i++) {
                CubicSpline<SplineCursor, ToFloatFunction<SplineCursor>> child =
                        compileSplineNode(origValues.get(i), unique, depth + 1);
                if (child == null) {
                    return null;
                }
                newValues.add(child);
            }
            PrecomputedCoordinate preCoord = new PrecomputedCoordinate(slot, coord.m_213850_(), coord.m_213849_());
            return new CubicSpline.Multipoint<>(
                    preCoord, mp.f_184320_(), newValues, mp.f_184322_(), mp.m_213850_(), mp.m_213849_());
        }
        return null;
    }

    private static Double2DoubleFunction resolveRarityMapper(Object mapper) {
        if (RARITY_MAPPER_FN == null || mapper == null) {
            return null;
        }
        try {
            return (Double2DoubleFunction) RARITY_MAPPER_FN.get(mapper);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static DensityFunction resolveZeroDensity() {
        try {
            return DensityFunctions.m_208263_();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Class<?> findClassByName(String className) {
        try {
            return Class.forName(className, false, BatchNoiseCompat.class.getClassLoader());
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Field findFieldByName(String className, String fieldName) {
        return findField(findClassByName(className), fieldName);
    }

    private static Field findField(Class<?> owner, String name) {
        if (owner == null || name == null) {
            return null;
        }
        try {
            Field f = owner.getDeclaredField(name);
            f.setAccessible(true);
            return f;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static ScratchFrame acquireFrame(int minLength) {
        ScratchStack stack = SCRATCH.get();
        if (stack.depth >= MAX_RECURSION_DEPTH) {
            return null;
        }
        int idx = stack.depth++;
        ScratchFrame frame = stack.frames[idx];
        if (frame == null) {
            frame = new ScratchFrame();
            stack.frames[idx] = frame;
        }
        frame.ensureCapacity(minLength);
        return frame;
    }

    private static void releaseFrame() {
        ScratchStack stack = SCRATCH.get();
        if (stack.depth > 0) {
            ScratchFrame frame = stack.frames[--stack.depth];
            if (frame != null) {
                frame.indexedProvider.root = null;
                frame.splineCursor.coordValues = null;
            }
        }
    }

    private static <V> V lookup(ConcurrentHashMap<WeakIdentityKey, V> map, Object key) {
        ProbeKey probe = PROBE_KEY.get();
        probe.target = key;
        probe.hash = System.identityHashCode(key);
        try {
            return map.get(probe);
        } finally {
            probe.target = null;
        }
    }

    private static void drainHandleQueue() {
        WeakIdentityKey stale;
        while ((stale = (WeakIdentityKey) HANDLE_QUEUE.poll()) != null) {
            BLENDED_CACHE.remove(stale);
            NORMAL_CACHE.remove(stale);
            SPLINE_CACHE.remove(stale);
        }
    }

    private static void trip(String site, Throwable failure) {
        if (!circuitTripped) {
            circuitTripped = true;
            OptimizationWarnings.fallback("batchNoise", site, failure);
        }
    }

    public static void clearCaches() {
        BLENDED_CACHE.clear();
        NORMAL_CACHE.clear();
        SPLINE_CACHE.clear();
        drainHandleQueue();
    }

    // ============================= INTERNAL DATA TYPES =============================

    private static final class BlendedEntry {
        final NativeNoiseBatch.BlendedHandle handle;

        BlendedEntry(NativeNoiseBatch.BlendedHandle handle) {
            this.handle = handle;
        }
    }

    private static final class NormalNoisePlan {
        static final NormalNoisePlan UNSUPPORTED = new NormalNoisePlan();

        final NativeNoiseBatch.NormalNoiseHandle fused;
        final NativeNoiseBatch.PerlinHandle first;
        final NativeNoiseBatch.PerlinHandle second;
        final double valueFactor;

        private NormalNoisePlan() {
            this.fused = null;
            this.first = null;
            this.second = null;
            this.valueFactor = 0.0D;
        }

        NormalNoisePlan(NativeNoiseBatch.NormalNoiseHandle fused) {
            this.fused = fused;
            this.first = null;
            this.second = null;
            this.valueFactor = 0.0D;
        }

        NormalNoisePlan(NativeNoiseBatch.PerlinHandle first, NativeNoiseBatch.PerlinHandle second, double valueFactor) {
            this.fused = null;
            this.first = first;
            this.second = second;
            this.valueFactor = valueFactor;
        }

        boolean isValid() {
            if (fused != null) {
                return fused.isValid();
            }
            return first != null && second != null && first.isValid() && second.isValid();
        }

        boolean supportsGrid() {
            return fused != null && fused.isValid();
        }

        boolean evalGrid(double x0, double dx, int nx,
                         double y0, double dy, int ny,
                         double z0, double dz, int nz,
                         int order, double[] out, int outOffset) {
            return fused != null && fused.evalGrid(x0, dx, nx, y0, dy, ny, z0, dz, nz, order, out, outOffset);
        }

        boolean evalCoords(double[] xs, double[] ys, double[] zs, double[] out, int n, ScratchFrame frame) {
            if (fused != null) {
                return fused.evalCoords(xs, ys, zs, out, n);
            }
            double[] xs2 = frame.xs2;
            double[] ys2 = frame.ys2;
            double[] zs2 = frame.zs2;
            double[] secondOut = frame.secondOut;
            for (int i = 0; i < n; i++) {
                xs2[i] = xs[i] * NORMAL_INPUT_FACTOR;
                ys2[i] = ys[i] * NORMAL_INPUT_FACTOR;
                zs2[i] = zs[i] * NORMAL_INPUT_FACTOR;
            }
            if (!first.evalCoords(xs, ys, zs, out, n, 0.0D, 0.0D, false)) {
                return false;
            }
            if (!second.evalCoords(xs2, ys2, zs2, secondOut, n, 0.0D, 0.0D, false)) {
                return false;
            }
            double scale = this.valueFactor;
            for (int i = 0; i < n; i++) {
                out[i] = (out[i] + secondOut[i]) * scale;
            }
            return true;
        }
    }

    private static final class PrecomputedSplinePlan {
        static final PrecomputedSplinePlan UNSUPPORTED = new PrecomputedSplinePlan();

        final boolean valid;
        final boolean isConstant;
        final boolean allYIndependent;
        final double constantValue;
        // A coordinate can be a NoiseChunk inner class. Holding it here would keep the
        // chunk's wrapped functions (including the weak spline key) reachable.
        final WeakReference<DensityFunction>[] uniqueCoords;
        final CubicSpline<SplineCursor, ToFloatFunction<SplineCursor>> compiled;

        private PrecomputedSplinePlan() {
            this.valid = false;
            this.isConstant = false;
            this.allYIndependent = false;
            this.constantValue = 0.0D;
            this.uniqueCoords = null;
            this.compiled = null;
        }

        PrecomputedSplinePlan(float constantValue) {
            this.valid = true;
            this.isConstant = true;
            this.allYIndependent = true;
            this.constantValue = constantValue;
            this.uniqueCoords = null;
            this.compiled = null;
        }

        @SuppressWarnings("unchecked")
        PrecomputedSplinePlan(List<DensityFunction> coords,
                              CubicSpline<SplineCursor, ToFloatFunction<SplineCursor>> compiled) {
            this.valid = true;
            this.isConstant = false;
            this.constantValue = 0.0D;
            this.compiled = compiled;
            this.uniqueCoords = (WeakReference<DensityFunction>[]) new WeakReference<?>[coords.size()];
            boolean independent = true;
            for (int i = 0; i < coords.size(); i++) {
                DensityFunction coord = coords.get(i);
                uniqueCoords[i] = new WeakReference<>(coord);
                independent = independent && isYIndependent(coord, 1);
            }
            this.allYIndependent = independent;
        }

        boolean fill(ScratchFrame frame, DensityFunction.ContextProvider provider, double[] array, int n) {
            DensityFunction[] inputs = frame.splineInputs;
            int count = uniqueCoords.length;
            try {
                // Pin every input before touching the provider so a miss can use vanilla safely.
                for (int i = 0; i < count; i++) {
                    inputs[i] = uniqueCoords[i].get();
                    if (inputs[i] == null) {
                        return false;
                    }
                }
                double[][] values = frame.exactSplineCoords(count, n);
                for (int i = 0; i < count; i++) {
                    inputs[i].m_207362_(values[i], provider);
                }
                SplineCursor cursor = frame.splineCursor;
                cursor.coordValues = values;
                for (int i = 0; i < n; i++) {
                    cursor.index = i;
                    array[i] = compiled.m_183321_(cursor);
                }
                return true;
            } finally {
                Arrays.fill(inputs, 0, count, null);
                frame.splineCursor.coordValues = null;
            }
        }
    }

    private static final class SplineCursor {
        double[][] coordValues;
        int index;
    }

    private static final class PrecomputedCoordinate implements ToFloatFunction<SplineCursor> {
        private final int slot;
        private final float minValue;
        private final float maxValue;

        PrecomputedCoordinate(int slot, float minValue, float maxValue) {
            this.slot = slot;
            this.minValue = minValue;
            this.maxValue = maxValue;
        }

        @Override
        public float m_183321_(SplineCursor cursor) {
            return (float) cursor.coordValues[slot][cursor.index];
        }

        @Override
        public float m_213850_() {
            return minValue;
        }

        @Override
        public float m_213849_() {
            return maxValue;
        }
    }

    private static final class ScratchStack {
        final ScratchFrame[] frames = new ScratchFrame[MAX_RECURSION_DEPTH];
        int depth;
    }

    private static final class ScratchFrame {
        int[] ix = new int[128];
        int[] iy = new int[128];
        int[] iz = new int[128];
        int[] activeIdx = new int[128];
        int[] auxIdx = new int[128];
        double[] xs = new double[128];
        double[] ys = new double[128];
        double[] zs = new double[128];
        double[] xs2 = new double[128];
        double[] ys2 = new double[128];
        double[] zs2 = new double[128];
        double[] secondOut = new double[128];
        double[] rarities = new double[128];
        double[] exactShiftX;
        double[] exactShiftY;
        double[] exactShiftZ;
        double[] exactFlat;
        double[] exactAux;
        double[] exactSub;
        double[][] splineCoords;
        final DensityFunction[] splineInputs = new DensityFunction[MAX_SPLINE_UNIQUE_COORDS];
        final FlatGridContextProvider flatProvider = new FlatGridContextProvider();
        final Quart3DGridContextProvider quartSliceProvider = new Quart3DGridContextProvider();
        final IndexedContextProvider indexedProvider = new IndexedContextProvider();
        final SplineCursor splineCursor = new SplineCursor();

        void ensureCapacity(int n) {
            if (xs.length < n) {
                int cap = Math.max(n, xs.length << 1);
                ix = new int[cap];
                iy = new int[cap];
                iz = new int[cap];
                activeIdx = new int[cap];
                auxIdx = new int[cap];
                xs = new double[cap];
                ys = new double[cap];
                zs = new double[cap];
                xs2 = new double[cap];
                ys2 = new double[cap];
                zs2 = new double[cap];
                secondOut = new double[cap];
                rarities = new double[cap];
            }
        }

        double[] exactShiftX(int n) {
            if (exactShiftX == null || exactShiftX.length != n) {
                exactShiftX = new double[n];
            }
            return exactShiftX;
        }

        double[] exactShiftY(int n) {
            if (exactShiftY == null || exactShiftY.length != n) {
                exactShiftY = new double[n];
            }
            return exactShiftY;
        }

        double[] exactShiftZ(int n) {
            if (exactShiftZ == null || exactShiftZ.length != n) {
                exactShiftZ = new double[n];
            }
            return exactShiftZ;
        }

        double[] exactFlat(int n) {
            if (exactFlat == null || exactFlat.length != n) {
                exactFlat = new double[n];
            }
            return exactFlat;
        }

        double[] exactAux(int n) {
            if (exactAux == null || exactAux.length != n) {
                exactAux = new double[n];
            }
            return exactAux;
        }

        double[] exactSub(int n) {
            if (exactSub == null || exactSub.length != n) {
                exactSub = new double[n];
            }
            return exactSub;
        }

        double[][] exactSplineCoords(int count, int n) {
            if (splineCoords == null || splineCoords.length < count) {
                splineCoords = new double[count][];
            }
            for (int c = 0; c < count; c++) {
                if (splineCoords[c] == null || splineCoords[c].length != n) {
                    splineCoords[c] = new double[n];
                }
            }
            return splineCoords;
        }
    }

    static final class IndexedContextProvider implements DensityFunction.ContextProvider {
        DensityFunction.ContextProvider root;
        int[] indices = new int[128];
        int length;
        int minIndex;
        int maxIndex;

        void reset(DensityFunction.ContextProvider parent, int[] localIndices, int count) {
            if (indices.length < count) {
                indices = new int[Math.max(count, indices.length << 1)];
            }
            this.length = count;
            int min = Integer.MAX_VALUE;
            int max = Integer.MIN_VALUE;
            if (parent instanceof IndexedContextProvider nested) {
                // Flatten nested indexed providers to a single hop from root.
                this.root = nested.root;
                int[] parentMap = nested.indices;
                for (int k = 0; k < count; k++) {
                    int mapped = parentMap[localIndices[k]];
                    indices[k] = mapped;
                    if (mapped < min) min = mapped;
                    if (mapped > max) max = mapped;
                }
            } else {
                this.root = parent;
                for (int k = 0; k < count; k++) {
                    int mapped = localIndices[k];
                    indices[k] = mapped;
                    if (mapped < min) min = mapped;
                    if (mapped > max) max = mapped;
                }
            }
            this.minIndex = min;
            this.maxIndex = max;
        }

        @Override
        public DensityFunction.FunctionContext m_207263_(int index) {
            return root.m_207263_(indices[index]);
        }

        @Override
        public void m_207207_(double[] values, DensityFunction function) {
            int n = values.length;
            DensityFunction.ContextProvider r = this.root;
            int[] idx = this.indices;
            for (int i = 0; i < n; i++) {
                values[i] = function.m_207386_(r.m_207263_(idx[i]));
            }
        }
    }

    public static final class FlatGridContextProvider
            implements DensityFunction.ContextProvider, DensityFunction.FunctionContext {
        int firstBlockX;
        int firstBlockZ;
        int step;
        int side;
        int total;
        private int curX;
        private int curZ;

        public FlatGridContextProvider() {}

        public void reset(int firstBlockX, int firstBlockZ, int step, int side) {
            this.firstBlockX = firstBlockX;
            this.firstBlockZ = firstBlockZ;
            this.step = step;
            this.side = side;
            this.total = side * side;
            this.curX = firstBlockX;
            this.curZ = firstBlockZ;
        }

        @Override
        public DensityFunction.FunctionContext m_207263_(int index) {
            int ix = index / side;
            int iz = index - ix * side;
            this.curX = firstBlockX + ix * step;
            this.curZ = firstBlockZ + iz * step;
            return this;
        }

        @Override
        public void m_207207_(double[] values, DensityFunction function) {
            int idx = 0;
            for (int ix = 0; ix < side; ix++) {
                this.curX = firstBlockX + ix * step;
                for (int iz = 0; iz < side; iz++) {
                    this.curZ = firstBlockZ + iz * step;
                    values[idx++] = function.m_207386_(this);
                }
            }
        }

        @Override
        public int m_207115_() {
            return curX;
        }

        @Override
        public int m_207114_() {
            return 0;
        }

        @Override
        public int m_207113_() {
            return curZ;
        }
    }

    /**
     * Regular 3D grid context provider in {@link NativeNoiseBatch#ORDER_YXZ} order
     * ({@code index = (iy * nx + ix) * nz + iz}), allowing whole-chunk biome grids to hit
     * ABI 8 AVX2 {@code evalGrid} directly and automatically collapse Y-independent subtrees
     * to a single {@code nx * nz} 2D pass broadcast across all {@code ny} layers.
     */
    public static final class Quart3DGridContextProvider
            implements DensityFunction.ContextProvider, DensityFunction.FunctionContext {
        int firstBlockX;
        int firstBlockY;
        int firstBlockZ;
        int step;
        int nx;
        int ny;
        int nz;
        int total;
        private int curX;
        private int curY;
        private int curZ;

        public Quart3DGridContextProvider() {}

        public void reset(int firstBlockX, int firstBlockY, int firstBlockZ,
                          int step, int nx, int ny, int nz) {
            this.firstBlockX = firstBlockX;
            this.firstBlockY = firstBlockY;
            this.firstBlockZ = firstBlockZ;
            this.step = step;
            this.nx = nx;
            this.ny = ny;
            this.nz = nz;
            this.total = nx * ny * nz;
            this.curX = firstBlockX;
            this.curY = firstBlockY;
            this.curZ = firstBlockZ;
        }

        @Override
        public DensityFunction.FunctionContext m_207263_(int index) {
            int gz = index % nz;
            int t = index / nz;
            int gx = t % nx;
            int gy = t / nx;
            this.curX = firstBlockX + gx * step;
            this.curY = firstBlockY + gy * step;
            this.curZ = firstBlockZ + gz * step;
            return this;
        }

        @Override
        public void m_207207_(double[] values, DensityFunction function) {
            int idx = 0;
            for (int gy = 0; gy < ny; gy++) {
                this.curY = firstBlockY + gy * step;
                for (int gx = 0; gx < nx; gx++) {
                    this.curX = firstBlockX + gx * step;
                    for (int gz = 0; gz < nz; gz++) {
                        this.curZ = firstBlockZ + gz * step;
                        values[idx++] = function.m_207386_(this);
                    }
                }
            }
        }

        @Override
        public int m_207115_() {
            return curX;
        }

        @Override
        public int m_207114_() {
            return curY;
        }

        @Override
        public int m_207113_() {
            return curZ;
        }
    }

    /**
     * Bounded 64-slot (32 sets x 2-way LRU) primitive {@code (blockX, blockZ) -> double} miss cache
     * attached lazily to {@code NoiseChunk$FlatCache} and {@code NoiseChunk$Cache2D}.
     *
     * <p>Zero loops, O(1) guaranteed worst-case lookup, zero steady-state allocations, and safe
     * handling of {@code (0, 0)} via {@link #EMPTY_KEY} ({@code Long.MIN_VALUE}) with direct
     * bypass if {@code key == EMPTY_KEY}.
     */
    public static final class Memo2D {
        public static final Memo2D BYPASS = new Memo2D(null);
        private static final int SET_MASK = 31;
        private static final int SLOTS = 64;
        private static final long EMPTY_KEY = Long.MIN_VALUE;

        private final long[] keys;
        private final double[] vals;

        Memo2D() {
            this.keys = new long[SLOTS];
            this.vals = new double[SLOTS];
            Arrays.fill(this.keys, EMPTY_KEY);
        }

        private Memo2D(long[] keys) {
            this.keys = keys;
            this.vals = null;
        }

        public boolean isBypass() {
            return this.keys == null;
        }

        void seed(long packedPos, double value) {
            long[] k = this.keys;
            if (k == null || packedPos == EMPTY_KEY) {
                return;
            }
            int bx = (int) packedPos;
            int bz = (int) (packedPos >>> 32);
            int slot0 = mixSetIndex(bx, bz) << 1;
            k[slot0] = packedPos;
            this.vals[slot0] = value;
        }

        public double getOrCompute(DensityFunction filler, DensityFunction.FunctionContext ctx) {
            long[] k = this.keys;
            if (k == null) {
                return filler.m_207386_(ctx);
            }
            int bx = ctx.m_207115_();
            int bz = ctx.m_207113_();
            long key = ChunkPos.m_45589_(bx, bz);
            return getOrComputePos(filler, ctx, bx, bz, key);
        }

        public double getOrComputePos(DensityFunction filler, DensityFunction.FunctionContext ctx,
                                      int bx, int bz, long key) {
            long[] k = this.keys;
            if (k == null || key == EMPTY_KEY) {
                return filler.m_207386_(ctx);
            }
            double[] v = this.vals;
            int slot0 = mixSetIndex(bx, bz) << 1;
            if (k[slot0] == key) {
                return v[slot0];
            }
            int slot1 = slot0 | 1;
            if (k[slot1] == key) {
                double hit = v[slot1];
                k[slot1] = k[slot0];
                v[slot1] = v[slot0];
                k[slot0] = key;
                v[slot0] = hit;
                return hit;
            }
            double computed = filler.m_207386_(ctx);
            k[slot1] = k[slot0];
            v[slot1] = v[slot0];
            k[slot0] = key;
            v[slot0] = computed;
            return computed;
        }

        private static int mixSetIndex(int x, int z) {
            int h = (x * 0x9E3779B9) ^ (z * 0x85EBCA6B);
            h ^= (h >>> 16);
            h *= 0x7FEB352D;
            h ^= (h >>> 15);
            return h & SET_MASK;
        }
    }

    private static final class WeakIdentityKey extends WeakReference<Object> {
        final int hash;

        WeakIdentityKey(Object referent, ReferenceQueue<Object> queue) {
            super(referent, queue);
            this.hash = System.identityHashCode(referent);
        }

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }
            Object mine = get();
            if (mine == null) {
                return false;
            }
            if (other instanceof WeakIdentityKey key) {
                return mine == key.get();
            }
            if (other instanceof ProbeKey probe) {
                return mine == probe.target;
            }
            return false;
        }
    }

    private static final class ProbeKey {
        Object target;
        int hash;

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public boolean equals(Object other) {
            if (other instanceof WeakIdentityKey key) {
                return target != null && target == key.get();
            }
            return false;
        }
    }
}
