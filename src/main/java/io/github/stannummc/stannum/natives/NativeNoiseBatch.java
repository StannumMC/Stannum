package io.github.stannummc.stannum.natives;

import it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import it.unimi.dsi.fastutil.doubles.DoubleImmutableList;
import it.unimi.dsi.fastutil.doubles.DoubleList;
import net.minecraft.world.level.levelgen.synth.BlendedNoise;
import net.minecraft.world.level.levelgen.synth.ImprovedNoise;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import org.lwjgl.system.MemoryUtil;

import java.lang.ref.Cleaner;
import java.lang.ref.Reference;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.DoubleBuffer;
import java.nio.IntBuffer;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Off-heap AVX2+FMA batch evaluator for vanilla {@link PerlinNoise} and 40-octave {@link BlendedNoise} (ABI 7).
 * Immutable permutation tables and octave parameters are pinned once in native memory and cleaned up via {@link Cleaner}.
 * Zero {@code GetPrimitiveArrayCritical} usage; supports both zero-copy raw off-heap pointers and heap-array wrappers.
 */
public final class NativeNoiseBatch {
    /** {@code (ix * nz + iz) * ny + iy} (Y fastest — NoiseChunk vertical columns). */
    public static final int ORDER_XZY = 0;
    /** {@code (ix * ny + iy) * nz + iz} (Z fastest). */
    public static final int ORDER_XYZ = 1;
    /** {@code (iy * nx + ix) * nz + iz} (Z fastest — NoiseChunk 3D cell loop with {@code dy = -1}). */
    public static final int ORDER_YXZ = 2;
    /** {@code (iy * nz + iz) * nx + ix} (X fastest). */
    public static final int ORDER_YZX = 3;

    private static final int MAX_OCTAVES = 32;
    private static final int PAIRS = 256;
    private static final int OCTAVE_BYTES = 6 * Double.BYTES + PAIRS * Character.BYTES; // 560 bytes
    private static final int MAX_BATCH_POINTS = 1_048_576;

    private static final Field IMPROVED_PERMUTATION = findField(ImprovedNoise.class, "f_75324_");
    private static final Field BLENDED_MIN = findField(BlendedNoise.class, "f_164288_");
    private static final Field BLENDED_MAX = findField(BlendedNoise.class, "f_164289_");
    private static final Field BLENDED_MAIN = findField(BlendedNoise.class, "f_164290_");
    private static final Field BLENDED_XZ_MULT = findField(BlendedNoise.class, "f_230456_");
    private static final Field BLENDED_Y_MULT = findField(BlendedNoise.class, "f_230457_");
    private static final Field BLENDED_XZ_FACTOR = findField(BlendedNoise.class, "f_230458_");
    private static final Field BLENDED_Y_FACTOR = findField(BlendedNoise.class, "f_230459_");
    private static final Field BLENDED_SMEAR = findField(BlendedNoise.class, "f_230460_");
    private static final Field NORMAL_VALUE_FACTOR = findField(NormalNoise.class, "f_75373_");
    private static final Field NORMAL_FIRST = findField(NormalNoise.class, "f_75374_");
    private static final Field NORMAL_SECOND = findField(NormalNoise.class, "f_75375_");
    private static final Field PERLIN_OCTAVES = findField(PerlinNoise.class, "f_75390_");
    private static final Field PERLIN_AMPLITUDES = findField(PerlinNoise.class, "f_75391_");
    private static final Field PERLIN_VALUE_FACTOR = findField(PerlinNoise.class, "f_75392_");
    private static final Field PERLIN_INPUT_FACTOR = findField(PerlinNoise.class, "f_75393_");

    private static final AtomicLong PERLIN_BATCH_CALLS = new AtomicLong();
    private static final AtomicLong BLENDED_BATCH_CALLS = new AtomicLong();
    private static final AtomicLong NORMAL_BATCH_CALLS = new AtomicLong();

    private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);

    private NativeNoiseBatch() {}

    public static boolean isAvailable() {
        return NativeKernels.available(NativeKernels.Kernel.NOISE_BATCH);
    }

    public static long getPerlinBatchCalls() {
        return PERLIN_BATCH_CALLS.get();
    }

    public static long getBlendedBatchCalls() {
        return BLENDED_BATCH_CALLS.get();
    }

    public static long getNormalBatchCalls() {
        return NORMAL_BATCH_CALLS.get();
    }

    public static void resetBatchCounters() {
        PERLIN_BATCH_CALLS.set(0L);
        BLENDED_BATCH_CALLS.set(0L);
        NORMAL_BATCH_CALLS.set(0L);
    }

    private static Field findField(Class<?> owner, String name) {
        try {
            Field f = owner.getDeclaredField(name);
            f.setAccessible(true);
            return f;
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }

    private static char[] extractPairs(ImprovedNoise octave) {
        if ((Object) octave instanceof NativePerlin.PermutationAccess access) {
            char[] pairs = access.stannum$permutationPairs();
            if (pairs != null && pairs.length == PAIRS) {
                return pairs;
            }
        }
        if (IMPROVED_PERMUTATION != null) {
            try {
                byte[] p = (byte[]) IMPROVED_PERMUTATION.get(octave);
                if (p != null && p.length == PAIRS) {
                    char[] pairs = new char[PAIRS];
                    for (int i = 0; i < PAIRS; i++) {
                        pairs[i] = (char) ((p[i] & 0xFF) | ((p[(i + 1) & 255] & 0xFF) << 8));
                    }
                    return pairs;
                }
            } catch (IllegalAccessException ignored) {
                return null;
            }
        }
        return null;
    }

    private static void putOctave(ByteBuffer buf, ImprovedNoise octave,
                                  double frequency, double amplitude, double valueFactor, char[] pairs) {
        buf.putDouble(frequency)
                .putDouble(octave.f_75321_)
                .putDouble(octave.f_75322_)
                .putDouble(octave.f_75323_)
                .putDouble(amplitude)
                .putDouble(valueFactor);
        for (int i = 0; i < PAIRS; i++) {
            buf.putChar(pairs[i]);
        }
    }

    private static void putEmptyOctave(ByteBuffer buf) {
        for (int i = 0; i < OCTAVE_BYTES / 8; i++) {
            buf.putLong(0L);
        }
    }

    // ============================= PERLIN HANDLE =============================

    public static final class PerlinHandle implements AutoCloseable {
        private final long nativeHandle;
        private final int octaveCount;
        private final NoiseState state;
        private final Cleaner.Cleanable cleanable;

        private PerlinHandle(long nativeHandle, int octaveCount) {
            this.nativeHandle = nativeHandle;
            this.octaveCount = octaveCount;
            this.state = new NoiseState(nativeHandle);
            this.cleanable = NativeKernels.registerHandle(this, state);
        }

        public static PerlinHandle registerPerlin(ImprovedNoise[] octaves, double[] amplitudes,
                                                  double[] inputFactors, double[] valueFactors) {
            if (!isAvailable() || octaves == null || amplitudes == null || inputFactors == null || valueFactors == null) {
                return null;
            }
            int len = octaves.length;
            if (len == 0 || len > MAX_OCTAVES || amplitudes.length < len
                    || inputFactors.length < len || valueFactors.length < len) {
                return null;
            }
            int active = 0;
            for (int i = 0; i < len; i++) {
                if (octaves[i] != null && amplitudes[i] != 0.0) {
                    active++;
                }
            }
            if (active == 0) {
                return null;
            }
            ByteBuffer buf = NativeKernels.tryAllocateDirect(active * OCTAVE_BYTES);
            if (buf == null) {
                return null;
            }
            for (int i = 0; i < len; i++) {
                ImprovedNoise oct = octaves[i];
                if (oct == null || amplitudes[i] == 0.0) {
                    continue;
                }
                char[] pairs = extractPairs(oct);
                if (pairs == null) {
                    return null;
                }
                putOctave(buf, oct, inputFactors[i], amplitudes[i], valueFactors[i], pairs);
            }
            long handle = NativeKernels.registerPerlinHandle(MemoryUtil.memAddress0(buf), active * OCTAVE_BYTES, active);
            Reference.reachabilityFence(buf);
            return handle > 0L ? new PerlinHandle(handle, active) : null;
        }

        public static PerlinHandle registerPerlin(ImprovedNoise[] octaves, DoubleList amplitudes,
                                                  double lowestFreqInputFactor, double lowestFreqValueFactor) {
            if (!isAvailable() || octaves == null || amplitudes == null) {
                return null;
            }
            if (amplitudes.getClass() != DoubleArrayList.class && amplitudes.getClass() != DoubleImmutableList.class) {
                return null;
            }
            int len = octaves.length;
            if (len == 0 || len > MAX_OCTAVES || amplitudes.size() < len) {
                return null;
            }
            int active = 0;
            for (int i = 0; i < len; i++) {
                if (octaves[i] != null && amplitudes.getDouble(i) != 0.0) {
                    active++;
                }
            }
            if (active == 0) {
                return null;
            }
            ByteBuffer buf = NativeKernels.tryAllocateDirect(active * OCTAVE_BYTES);
            if (buf == null) {
                return null;
            }
            double freq = lowestFreqInputFactor;
            double vfac = lowestFreqValueFactor;
            for (int i = 0; i < len; i++) {
                ImprovedNoise oct = octaves[i];
                double amp = amplitudes.getDouble(i);
                if (oct != null && amp != 0.0) {
                    char[] pairs = extractPairs(oct);
                    if (pairs == null) {
                        return null;
                    }
                    putOctave(buf, oct, freq, amp, vfac, pairs);
                }
                freq *= 2.0;
                vfac /= 2.0;
            }
            long handle = NativeKernels.registerPerlinHandle(MemoryUtil.memAddress0(buf), active * OCTAVE_BYTES, active);
            Reference.reachabilityFence(buf);
            return handle > 0L ? new PerlinHandle(handle, active) : null;
        }

        public boolean isValid() {
            return nativeHandle > 0L && !state.freed.get();
        }

        public int octaveCount() {
            return octaveCount;
        }

        public boolean evalCoordsRaw(long xPtr, long yPtr, long zPtr, long outPtr, int count,
                                     double yScale, double yLimit, boolean useOrigin) {
            if (!isValid() || !isAvailable() || count <= 0 || count > MAX_BATCH_POINTS
                    || xPtr == 0L || yPtr == 0L || zPtr == 0L || outPtr == 0L) {
                return false;
            }
            try {
                boolean ok = NativeKernels.evalPerlinCoordsRaw(nativeHandle, xPtr, yPtr, zPtr, outPtr,
                        count, yScale, yLimit, useOrigin);
                if (ok) PERLIN_BATCH_CALLS.incrementAndGet();
                return ok;
            } finally {
                Reference.reachabilityFence(this);
            }
        }

        public boolean evalCoords(double[] xs, double[] ys, double[] zs, double[] out, int count,
                                  double yScale, double yLimit, boolean useOrigin) {
            if (!isValid() || !isAvailable() || count <= 0 || count > MAX_BATCH_POINTS
                    || xs == null || ys == null || zs == null || out == null
                    || xs.length < count || ys.length < count || zs.length < count || out.length < count) {
                return false;
            }
            Scratch scratch = SCRATCH.get();
            if (scratch.inUse) {
                return false;
            }
            scratch.inUse = true;
            try {
                if (!scratch.ensureDoubleCoords(count)) {
                    return false;
                }
                scratch.doubles.put(0, xs, 0, count);
                scratch.doubles.put(count, ys, 0, count);
                scratch.doubles.put(count * 2, zs, 0, count);
                long base = scratch.doubleAddr;
                long strideBytes = (long) count * Double.BYTES;
                boolean ok = NativeKernels.evalPerlinCoordsRaw(
                        nativeHandle,
                        base,
                        base + strideBytes,
                        base + strideBytes * 2L,
                        base + strideBytes * 3L,
                        count, yScale, yLimit, useOrigin);
                if (ok) {
                    PERLIN_BATCH_CALLS.incrementAndGet();
                    scratch.doubles.get(count * 3, out, 0, count);
                }
                return ok;
            } finally {
                scratch.inUse = false;
                Reference.reachabilityFence(this);
            }
        }

        public boolean evalGridRaw(double x0, double dx, int nx,
                                   double y0, double dy, int ny,
                                   double z0, double dz, int nz,
                                   int order, double yScale, double yLimit, boolean useOrigin,
                                   long outPtr) {
            if (!isValid() || !isAvailable() || nx <= 0 || ny <= 0 || nz <= 0 || outPtr == 0L) {
                return false;
            }
            long total = (long) nx * ny * nz;
            if (total <= 0L || total > MAX_BATCH_POINTS) {
                return false;
            }
            int outCapBytes = (int) (total * Double.BYTES);
            try {
                boolean ok = NativeKernels.evalPerlinGridRaw(nativeHandle, x0, dx, nx, y0, dy, ny, z0, dz, nz,
                        order, yScale, yLimit, useOrigin, outPtr, outCapBytes);
                if (ok) PERLIN_BATCH_CALLS.incrementAndGet();
                return ok;
            } finally {
                Reference.reachabilityFence(this);
            }
        }

        public boolean evalGrid(double x0, double dx, int nx,
                                double y0, double dy, int ny,
                                double z0, double dz, int nz,
                                int order, double yScale, double yLimit, boolean useOrigin,
                                double[] out, int outOffset) {
            if (!isValid() || !isAvailable() || nx <= 0 || ny <= 0 || nz <= 0 || out == null || outOffset < 0) {
                return false;
            }
            long totalL = (long) nx * ny * nz;
            if (totalL <= 0L || totalL > MAX_BATCH_POINTS || outOffset + totalL > out.length) {
                return false;
            }
            int total = (int) totalL;
            Scratch scratch = SCRATCH.get();
            if (scratch.inUse) {
                return false;
            }
            scratch.inUse = true;
            try {
                if (!scratch.ensureDoubleOut(total)) {
                    return false;
                }
                boolean ok = NativeKernels.evalPerlinGridRaw(nativeHandle, x0, dx, nx, y0, dy, ny, z0, dz, nz,
                        order, yScale, yLimit, useOrigin, scratch.doubleAddr, total * Double.BYTES);
                if (ok) {
                    PERLIN_BATCH_CALLS.incrementAndGet();
                    scratch.doubles.get(0, out, outOffset, total);
                }
                return ok;
            } finally {
                scratch.inUse = false;
                Reference.reachabilityFence(this);
            }
        }

        @Override
        public void close() {
            cleanable.clean();
        }
    }

    // ============================= BLENDED NOISE HANDLE =============================

    public static final class BlendedHandle implements AutoCloseable {
        private final long nativeHandle;
        private final NoiseState state;
        private final Cleaner.Cleanable cleanable;

        private BlendedHandle(long nativeHandle) {
            this.nativeHandle = nativeHandle;
            this.state = new NoiseState(nativeHandle);
            this.cleanable = NativeKernels.registerHandle(this, state);
        }

        /**
         * Registers a 40-octave BlendedNoise. Octaves MUST be passed in {@code PerlinNoise.m_75424_(i)}
         * ({@code getOctaveNoise(i)}) order for {@code i = 0..15} (min/max) and {@code i = 0..7} (main). Null entries allowed.
         */
        public static BlendedHandle registerBlended(ImprovedNoise[] minOctaves16,
                                                    ImprovedNoise[] maxOctaves16,
                                                    ImprovedNoise[] mainOctaves8,
                                                    double xzMultiplier, double yMultiplier,
                                                    double xzFactor, double yFactor,
                                                    double smearScaleMultiplier) {
            if (!isAvailable() || minOctaves16 == null || maxOctaves16 == null || mainOctaves8 == null
                    || minOctaves16.length < 16 || maxOctaves16.length < 16 || mainOctaves8.length < 8) {
                return null;
            }
            int byteLen = 40 * OCTAVE_BYTES;
            ByteBuffer buf = NativeKernels.tryAllocateDirect(byteLen);
            if (buf == null) {
                return null;
            }
            long presentMask = 0L;

            for (int i = 0; i < 16; i++) {
                ImprovedNoise oct = minOctaves16[i];
                if (oct != null) {
                    char[] pairs = extractPairs(oct);
                    if (pairs == null) return null;
                    putOctave(buf, oct, 1.0, 1.0, 1.0, pairs);
                    presentMask |= (1L << i);
                } else {
                    putEmptyOctave(buf);
                }
            }
            for (int i = 0; i < 16; i++) {
                ImprovedNoise oct = maxOctaves16[i];
                if (oct != null) {
                    char[] pairs = extractPairs(oct);
                    if (pairs == null) return null;
                    putOctave(buf, oct, 1.0, 1.0, 1.0, pairs);
                    presentMask |= (1L << (16 + i));
                } else {
                    putEmptyOctave(buf);
                }
            }
            for (int i = 0; i < 8; i++) {
                ImprovedNoise oct = mainOctaves8[i];
                if (oct != null) {
                    char[] pairs = extractPairs(oct);
                    if (pairs == null) return null;
                    putOctave(buf, oct, 1.0, 1.0, 1.0, pairs);
                    presentMask |= (1L << (32 + i));
                } else {
                    putEmptyOctave(buf);
                }
            }

            long handle = NativeKernels.registerBlendedHandle(MemoryUtil.memAddress0(buf), byteLen, presentMask,
                    xzMultiplier, yMultiplier, xzFactor, yFactor, smearScaleMultiplier);
            Reference.reachabilityFence(buf);
            return handle > 0L ? new BlendedHandle(handle) : null;
        }

        public static BlendedHandle registerBlended(BlendedNoise noise) {
            if (!isAvailable() || noise == null
                    || BLENDED_MIN == null || BLENDED_MAX == null || BLENDED_MAIN == null
                    || BLENDED_XZ_MULT == null || BLENDED_Y_MULT == null
                    || BLENDED_XZ_FACTOR == null || BLENDED_Y_FACTOR == null || BLENDED_SMEAR == null) {
                return null;
            }
            try {
                PerlinNoise minNoise = (PerlinNoise) BLENDED_MIN.get(noise);
                PerlinNoise maxNoise = (PerlinNoise) BLENDED_MAX.get(noise);
                PerlinNoise mainNoise = (PerlinNoise) BLENDED_MAIN.get(noise);
                if (minNoise == null || maxNoise == null || mainNoise == null) {
                    return null;
                }
                ImprovedNoise[] minOct = new ImprovedNoise[16];
                ImprovedNoise[] maxOct = new ImprovedNoise[16];
                ImprovedNoise[] mainOct = new ImprovedNoise[8];
                for (int i = 0; i < 16; i++) {
                    minOct[i] = minNoise.m_75424_(i);
                    maxOct[i] = maxNoise.m_75424_(i);
                }
                for (int i = 0; i < 8; i++) {
                    mainOct[i] = mainNoise.m_75424_(i);
                }
                return registerBlended(
                        minOct, maxOct, mainOct,
                        BLENDED_XZ_MULT.getDouble(noise),
                        BLENDED_Y_MULT.getDouble(noise),
                        BLENDED_XZ_FACTOR.getDouble(noise),
                        BLENDED_Y_FACTOR.getDouble(noise),
                        BLENDED_SMEAR.getDouble(noise));
            } catch (IllegalAccessException | RuntimeException ignored) {
                return null;
            }
        }

        public boolean isValid() {
            return nativeHandle > 0L && !state.freed.get();
        }

        public boolean evalCoordsRaw(long xIntPtr, long yIntPtr, long zIntPtr, long outDoublePtr, int count) {
            if (!isValid() || !isAvailable() || count <= 0 || count > MAX_BATCH_POINTS
                    || xIntPtr == 0L || yIntPtr == 0L || zIntPtr == 0L || outDoublePtr == 0L) {
                return false;
            }
            try {
                boolean ok = NativeKernels.evalBlendedCoordsRaw(nativeHandle, xIntPtr, yIntPtr, zIntPtr, outDoublePtr, count);
                if (ok) BLENDED_BATCH_CALLS.incrementAndGet();
                return ok;
            } finally {
                Reference.reachabilityFence(this);
            }
        }

        public boolean evalCoords(int[] xs, int[] ys, int[] zs, double[] out, int count) {
            if (!isValid() || !isAvailable() || count <= 0 || count > MAX_BATCH_POINTS
                    || xs == null || ys == null || zs == null || out == null
                    || xs.length < count || ys.length < count || zs.length < count || out.length < count) {
                return false;
            }
            Scratch scratch = SCRATCH.get();
            if (scratch.inUse) {
                return false;
            }
            scratch.inUse = true;
            try {
                if (!scratch.ensureIntCoords(count) || !scratch.ensureDoubleOut(count)) {
                    return false;
                }
                scratch.ints.put(0, xs, 0, count);
                scratch.ints.put(count, ys, 0, count);
                scratch.ints.put(count * 2, zs, 0, count);
                long ibase = scratch.intAddr;
                long istride = (long) count * Integer.BYTES;
                boolean ok = NativeKernels.evalBlendedCoordsRaw(
                        nativeHandle,
                        ibase,
                        ibase + istride,
                        ibase + istride * 2L,
                        scratch.doubleAddr,
                        count);
                if (ok) {
                    BLENDED_BATCH_CALLS.incrementAndGet();
                    scratch.doubles.get(0, out, 0, count);
                }
                return ok;
            } finally {
                scratch.inUse = false;
                Reference.reachabilityFence(this);
            }
        }

        public boolean evalGridRaw(int x0, int dx, int nx,
                                   int y0, int dy, int ny,
                                   int z0, int dz, int nz,
                                   int order, long outDoublePtr) {
            if (!isValid() || !isAvailable() || nx <= 0 || ny <= 0 || nz <= 0 || outDoublePtr == 0L) {
                return false;
            }
            long total = (long) nx * ny * nz;
            if (total <= 0L || total > MAX_BATCH_POINTS) {
                return false;
            }
            int outCapBytes = (int) (total * Double.BYTES);
            try {
                boolean ok = NativeKernels.evalBlendedGridRaw(nativeHandle, x0, dx, nx, y0, dy, ny, z0, dz, nz,
                        order, outDoublePtr, outCapBytes);
                if (ok) BLENDED_BATCH_CALLS.incrementAndGet();
                return ok;
            } finally {
                Reference.reachabilityFence(this);
            }
        }

        public boolean evalGrid(int x0, int dx, int nx,
                                int y0, int dy, int ny,
                                int z0, int dz, int nz,
                                int order, double[] out, int outOffset) {
            if (!isValid() || !isAvailable() || nx <= 0 || ny <= 0 || nz <= 0 || out == null || outOffset < 0) {
                return false;
            }
            long totalL = (long) nx * ny * nz;
            if (totalL <= 0L || totalL > MAX_BATCH_POINTS || outOffset + totalL > out.length) {
                return false;
            }
            int total = (int) totalL;
            Scratch scratch = SCRATCH.get();
            if (scratch.inUse) {
                return false;
            }
            scratch.inUse = true;
            try {
                if (!scratch.ensureDoubleOut(total)) {
                    return false;
                }
                boolean ok = NativeKernels.evalBlendedGridRaw(nativeHandle, x0, dx, nx, y0, dy, ny, z0, dz, nz,
                        order, scratch.doubleAddr, total * Double.BYTES);
                if (ok) {
                    BLENDED_BATCH_CALLS.incrementAndGet();
                    scratch.doubles.get(0, out, outOffset, total);
                }
                return ok;
            } finally {
                scratch.inUse = false;
                Reference.reachabilityFence(this);
            }
        }

        @Override
        public void close() {
            cleanable.clean();
        }
    }

    // ============================= FUSED NORMAL NOISE HANDLE (ABI 8) =============================

    public static final class NormalNoiseHandle implements AutoCloseable {
        private final long nativeHandle;
        private final int firstOctaveCount;
        private final int secondOctaveCount;
        private final NoiseState state;
        private final Cleaner.Cleanable cleanable;

        private NormalNoiseHandle(long nativeHandle, int firstOctaveCount, int secondOctaveCount) {
            this.nativeHandle = nativeHandle;
            this.firstOctaveCount = firstOctaveCount;
            this.secondOctaveCount = secondOctaveCount;
            this.state = new NoiseState(nativeHandle);
            this.cleanable = NativeKernels.registerHandle(this, state);
        }

        public static NormalNoiseHandle registerNormalNoise(
                ImprovedNoise[] firstOctaves, double[] firstAmps, double firstInputFactor, double firstValueFactor,
                ImprovedNoise[] secondOctaves, double[] secondAmps, double secondInputFactor, double secondValueFactor,
                double overallValueFactor) {
            if (!isAvailable() || firstOctaves == null || firstAmps == null
                    || secondOctaves == null || secondAmps == null
                    || firstOctaves.length > MAX_OCTAVES || secondOctaves.length > MAX_OCTAVES
                    || firstAmps.length < firstOctaves.length || secondAmps.length < secondOctaves.length) {
                return null;
            }
            int fc = countActive(firstOctaves, firstAmps);
            int sc = countActive(secondOctaves, secondAmps);
            int total = fc + sc;
            if (total == 0) {
                long handle = NativeKernels.registerNormalNoiseHandle(0L, 0, 0, 0, overallValueFactor);
                return handle > 0L ? new NormalNoiseHandle(handle, 0, 0) : null;
            }
            int byteLen = total * OCTAVE_BYTES;
            ByteBuffer buf = NativeKernels.tryAllocateDirect(byteLen);
            if (buf == null) {
                return null;
            }
            if (!packOctaves(buf, firstOctaves, firstAmps, firstInputFactor, firstValueFactor)
                    || !packOctaves(buf, secondOctaves, secondAmps, secondInputFactor, secondValueFactor)) {
                return null;
            }
            long handle = NativeKernels.registerNormalNoiseHandle(
                    MemoryUtil.memAddress0(buf), byteLen, fc, sc, overallValueFactor);
            Reference.reachabilityFence(buf);
            return handle > 0L ? new NormalNoiseHandle(handle, fc, sc) : null;
        }

        public static NormalNoiseHandle registerNormalNoise(
                ImprovedNoise[] firstOctaves, DoubleList firstAmps, double firstInputFactor, double firstValueFactor,
                ImprovedNoise[] secondOctaves, DoubleList secondAmps, double secondInputFactor, double secondValueFactor,
                double overallValueFactor) {
            if (!isAvailable() || firstOctaves == null || firstAmps == null
                    || secondOctaves == null || secondAmps == null
                    || (firstAmps.getClass() != DoubleArrayList.class && firstAmps.getClass() != DoubleImmutableList.class)
                    || (secondAmps.getClass() != DoubleArrayList.class && secondAmps.getClass() != DoubleImmutableList.class)
                    || firstOctaves.length > MAX_OCTAVES || secondOctaves.length > MAX_OCTAVES
                    || firstAmps.size() < firstOctaves.length || secondAmps.size() < secondOctaves.length) {
                return null;
            }
            double[] fa = new double[firstOctaves.length];
            for (int i = 0; i < fa.length; i++) fa[i] = firstAmps.getDouble(i);
            double[] sa = new double[secondOctaves.length];
            for (int i = 0; i < sa.length; i++) sa[i] = secondAmps.getDouble(i);
            return registerNormalNoise(firstOctaves, fa, firstInputFactor, firstValueFactor,
                    secondOctaves, sa, secondInputFactor, secondValueFactor, overallValueFactor);
        }

        public static NormalNoiseHandle registerNormalNoise(NormalNoise noise) {
            if (!isAvailable() || noise == null
                    || NORMAL_VALUE_FACTOR == null || NORMAL_FIRST == null || NORMAL_SECOND == null
                    || PERLIN_OCTAVES == null || PERLIN_AMPLITUDES == null
                    || PERLIN_VALUE_FACTOR == null || PERLIN_INPUT_FACTOR == null) {
                return null;
            }
            try {
                PerlinNoise first = (PerlinNoise) NORMAL_FIRST.get(noise);
                PerlinNoise second = (PerlinNoise) NORMAL_SECOND.get(noise);
                if (first == null || second == null) {
                    return null;
                }
                return registerNormalNoise(
                        (ImprovedNoise[]) PERLIN_OCTAVES.get(first),
                        (DoubleList) PERLIN_AMPLITUDES.get(first),
                        PERLIN_INPUT_FACTOR.getDouble(first),
                        PERLIN_VALUE_FACTOR.getDouble(first),
                        (ImprovedNoise[]) PERLIN_OCTAVES.get(second),
                        (DoubleList) PERLIN_AMPLITUDES.get(second),
                        PERLIN_INPUT_FACTOR.getDouble(second),
                        PERLIN_VALUE_FACTOR.getDouble(second),
                        NORMAL_VALUE_FACTOR.getDouble(noise));
            } catch (IllegalAccessException | RuntimeException ignored) {
                return null;
            }
        }

        private static int countActive(ImprovedNoise[] octaves, double[] amps) {
            int active = 0;
            for (int i = 0; i < octaves.length; i++) {
                if (octaves[i] != null && amps[i] != 0.0) {
                    active++;
                }
            }
            return active;
        }

        private static boolean packOctaves(ByteBuffer buf, ImprovedNoise[] octaves, double[] amps,
                                           double lowestInputFactor, double lowestValueFactor) {
            double freq = lowestInputFactor;
            double vfac = lowestValueFactor;
            for (int i = 0; i < octaves.length; i++) {
                ImprovedNoise oct = octaves[i];
                double amp = amps[i];
                if (oct != null && amp != 0.0) {
                    char[] pairs = extractPairs(oct);
                    if (pairs == null) {
                        return false;
                    }
                    putOctave(buf, oct, freq, amp, vfac, pairs);
                }
                freq *= 2.0;
                vfac /= 2.0;
            }
            return true;
        }

        public boolean isValid() {
            return nativeHandle > 0L && !state.freed.get();
        }

        public int firstOctaveCount() {
            return firstOctaveCount;
        }

        public int secondOctaveCount() {
            return secondOctaveCount;
        }

        public boolean evalCoordsRaw(long xPtr, long yPtr, long zPtr, long outPtr, int count) {
            if (!isValid() || !isAvailable() || count <= 0 || count > MAX_BATCH_POINTS
                    || xPtr == 0L || yPtr == 0L || zPtr == 0L || outPtr == 0L) {
                return false;
            }
            try {
                boolean ok = NativeKernels.evalNormalCoordsRaw(nativeHandle, xPtr, yPtr, zPtr, outPtr, count);
                if (ok) NORMAL_BATCH_CALLS.incrementAndGet();
                return ok;
            } finally {
                Reference.reachabilityFence(this);
            }
        }

        public boolean evalCoords(double[] xs, double[] ys, double[] zs, double[] out, int count) {
            if (!isValid() || !isAvailable() || count <= 0 || count > MAX_BATCH_POINTS
                    || xs == null || ys == null || zs == null || out == null
                    || xs.length < count || ys.length < count || zs.length < count || out.length < count) {
                return false;
            }
            Scratch scratch = SCRATCH.get();
            if (scratch.inUse) {
                return false;
            }
            scratch.inUse = true;
            try {
                if (!scratch.ensureDoubleCoords(count)) {
                    return false;
                }
                scratch.doubles.put(0, xs, 0, count);
                scratch.doubles.put(count, ys, 0, count);
                scratch.doubles.put(count * 2, zs, 0, count);
                long base = scratch.doubleAddr;
                long strideBytes = (long) count * Double.BYTES;
                boolean ok = NativeKernels.evalNormalCoordsRaw(
                        nativeHandle,
                        base,
                        base + strideBytes,
                        base + strideBytes * 2L,
                        base + strideBytes * 3L,
                        count);
                if (ok) {
                    NORMAL_BATCH_CALLS.incrementAndGet();
                    scratch.doubles.get(count * 3, out, 0, count);
                }
                return ok;
            } finally {
                scratch.inUse = false;
                Reference.reachabilityFence(this);
            }
        }

        public boolean evalGridRaw(double x0, double dx, int nx,
                                   double y0, double dy, int ny,
                                   double z0, double dz, int nz,
                                   int order, long outPtr) {
            if (!isValid() || !isAvailable() || nx <= 0 || ny <= 0 || nz <= 0 || outPtr == 0L) {
                return false;
            }
            long total = (long) nx * ny * nz;
            if (total <= 0L || total > MAX_BATCH_POINTS) {
                return false;
            }
            int outCapBytes = (int) (total * Double.BYTES);
            try {
                boolean ok = NativeKernels.evalNormalGridRaw(nativeHandle, x0, dx, nx, y0, dy, ny, z0, dz, nz,
                        order, outPtr, outCapBytes);
                if (ok) NORMAL_BATCH_CALLS.incrementAndGet();
                return ok;
            } finally {
                Reference.reachabilityFence(this);
            }
        }

        public boolean evalGrid(double x0, double dx, int nx,
                                double y0, double dy, int ny,
                                double z0, double dz, int nz,
                                int order, double[] out, int outOffset) {
            if (!isValid() || !isAvailable() || nx <= 0 || ny <= 0 || nz <= 0 || out == null || outOffset < 0) {
                return false;
            }
            long totalL = (long) nx * ny * nz;
            if (totalL <= 0L || totalL > MAX_BATCH_POINTS || outOffset + totalL > out.length) {
                return false;
            }
            int total = (int) totalL;
            Scratch scratch = SCRATCH.get();
            if (scratch.inUse) {
                return false;
            }
            scratch.inUse = true;
            try {
                if (!scratch.ensureDoubleOut(total)) {
                    return false;
                }
                boolean ok = NativeKernels.evalNormalGridRaw(nativeHandle, x0, dx, nx, y0, dy, ny, z0, dz, nz,
                        order, scratch.doubleAddr, total * Double.BYTES);
                if (ok) {
                    NORMAL_BATCH_CALLS.incrementAndGet();
                    scratch.doubles.get(0, out, outOffset, total);
                }
                return ok;
            } finally {
                scratch.inUse = false;
                Reference.reachabilityFence(this);
            }
        }

        @Override
        public void close() {
            cleanable.clean();
        }
    }

    private static final class NoiseState implements Runnable {
        private final long handle;
        private final AtomicBoolean freed = new AtomicBoolean();

        private NoiseState(long handle) {
            this.handle = handle;
        }

        @Override
        public void run() {
            if (freed.compareAndSet(false, true)) {
                NativeKernels.freeNoiseHandle(handle);
            }
        }
    }

    private static final class Scratch {
        ByteBuffer doubleBuf;
        DoubleBuffer doubles;
        long doubleAddr;

        ByteBuffer intBuf;
        IntBuffer ints;
        long intAddr;

        boolean inUse;

        boolean ensureDoubleCoords(int count) {
            return ensureDoubleOut(count * 4);
        }

        boolean ensureDoubleOut(int doublesNeeded) {
            long bytesL = (long) doublesNeeded * Double.BYTES;
            if (bytesL <= 0L || bytesL > Integer.MAX_VALUE) {
                return false;
            }
            int bytes = (int) bytesL;
            if (doubleBuf == null || doubleBuf.capacity() < bytes) {
                int rounded = Integer.highestOneBit(bytes - 1) << 1;
                int cap = rounded >= bytes ? Math.max(4096, rounded) : bytes;
                ByteBuffer next = NativeKernels.tryAllocateDirect(cap);
                if (next == null && cap > bytes) {
                    next = NativeKernels.tryAllocateDirect(bytes);
                }
                if (next == null) {
                    return false;
                }
                doubleBuf = next;
                doubles = next.asDoubleBuffer();
                doubleAddr = MemoryUtil.memAddress0(next);
            }
            return true;
        }

        boolean ensureIntCoords(int count) {
            long bytesL = (long) count * 3L * Integer.BYTES;
            if (bytesL <= 0L || bytesL > Integer.MAX_VALUE) {
                return false;
            }
            int bytes = (int) bytesL;
            if (intBuf == null || intBuf.capacity() < bytes) {
                int rounded = Integer.highestOneBit(bytes - 1) << 1;
                int cap = rounded >= bytes ? Math.max(4096, rounded) : bytes;
                ByteBuffer next = NativeKernels.tryAllocateDirect(cap);
                if (next == null && cap > bytes) {
                    next = NativeKernels.tryAllocateDirect(bytes);
                }
                if (next == null) {
                    return false;
                }
                intBuf = next;
                ints = next.asIntBuffer();
                intAddr = MemoryUtil.memAddress0(next);
            }
            return true;
        }
    }
}
