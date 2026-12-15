package io.github.stannummc.stannum.natives;

import net.minecraft.util.SimpleBitStorage;
import net.minecraft.world.level.chunk.HashMapPalette;
import net.minecraft.world.level.chunk.LinearPalette;
import net.minecraft.world.level.chunk.Palette;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.LongBuffer;
import java.util.Arrays;
import java.util.Objects;

public final class NativeTerrain {
    public static final int SORT_MODE_DISTANCE_SQ = 0;
    public static final int SORT_MODE_ORTHO_Z = 1;
    public static final int XHFP_VERTEX_STRIDE = 40;
    public static final int XHFP_QUAD_BYTES = XHFP_VERTEX_STRIDE * 4;

    private static final int SECTION_SIZE = 4096;
    static final int MAX_SECTION_RUNS = 512;
    private static final int MIN_QUADS = 512;
    private static final int MAX_QUADS = 65_536;
    private static final int MAX_DIRECT_QUADS_U16 = 16_384;
    private static final int MAX_DIRECT_QUADS_U32 = 262_144;
    private static final int[] EXPECTED_WORD_LENGTH = new int[9];
    private static final long[] RUN_HEAVY_MASK = new long[9];
    private static final long[] RUN_HEAVY_USED = new long[9];
    private static final long[] RUN_HEAVY_REPEAT = new long[9];
    private static final ThreadLocal<Section> SECTIONS = ThreadLocal.withInitial(Section::new);
    private static final ThreadLocal<Sort> SORTS = ThreadLocal.withInitial(Sort::new);

    static {
        for (int bits = 4; bits <= 8; bits++) {
            int entries = 64 / bits;
            long mask = (1L << bits) - 1L;
            long used = -1L >>> (64 - bits * entries);
            EXPECTED_WORD_LENGTH[bits] = (SECTION_SIZE + entries - 1) / entries;
            RUN_HEAVY_MASK[bits] = mask;
            RUN_HEAVY_USED[bits] = used;
            RUN_HEAVY_REPEAT[bits] = Long.divideUnsigned(used, mask);
        }
    }

    private NativeTerrain() {}

    // ============================= S2: XHFPTerrainVertex AVX2 8-QUAD FINALIZER =============================

    public static boolean isXhfpAvailable() {
        return NativeKernels.available(NativeKernels.Kernel.XHFP_TERRAIN);
    }

    /**
     * Zero-copy in-place AVX2 8-quad finalizer for Oculus {@code XHFPTerrainVertex} (40B stride, 160B/quad).
     * Reads quantized u16 pos (+0,+2,+4), UV (+12,+14), and {@code flipUpcomingNormal} bit 0 from vertex 3's +28
     * ({@code quadBase + 148}); leaves +20 ({@code midTexCoord}) intact; writes {@code NormI8} tangent (+24) and
     * normal (+28) to all 4 vertices.
     */
    public static boolean finalizeXhfTerrainQuads(long bufPtr, int startByte, int quadCount) {
        return finalizeXhfTerrainQuads(bufPtr, -1, startByte, quadCount);
    }

    public static boolean finalizeXhfTerrainQuads(long bufPtr, int bufCapBytes, int startByte, int quadCount) {
        if (!isXhfpAvailable() || bufPtr == 0L || startByte < 0 || quadCount < 0) {
            return false;
        }
        if (quadCount == 0) {
            return true;
        }
        if (bufCapBytes >= 0 && (long) startByte + (long) quadCount * XHFP_QUAD_BYTES > bufCapBytes) {
            return false;
        }
        return NativeKernels.finalizeXhfp(bufPtr, bufCapBytes, startByte, quadCount);
    }

    // ============================= A1: ZERO-COPY FUSED DIRECT QUAD SORT =============================

    public static boolean isSortDirectAvailable() {
        return NativeKernels.available(NativeKernels.Kernel.SORT_DIRECT);
    }

    /**
     * 100% zero-copy fused vertex quad center extraction -> AVX2 dist² -> stable radix sort -> direct u16/u32
     * index buffer emission ({@code 0,1,2,2,3,0} winding per quad).
     */
    public static boolean sortQuadsDirect(long vertBufPtr, int vertStartByte, int vertexStrideBytes, int quadCount,
                                          float camX, float camY, float camZ, int sortMode,
                                          long outIndexPtr, int outIndexCapBytes, boolean indexU32) {
        return sortQuadsDirectWithCenters(vertBufPtr, vertStartByte, vertexStrideBytes, quadCount,
                camX, camY, camZ, sortMode, 0L, outIndexPtr, outIndexCapBytes, indexU32);
    }

    public static boolean sortQuadsDirectWithCenters(long vertBufPtr, int vertStartByte, int vertexStrideBytes,
                                                     int quadCount, float camX, float camY, float camZ, int sortMode,
                                                     long outCentersPtr, long outIndexPtr, int outIndexCapBytes,
                                                     boolean indexU32) {
        int maxQuads = indexU32 ? MAX_DIRECT_QUADS_U32 : MAX_DIRECT_QUADS_U16;
        if (!isSortDirectAvailable() || vertBufPtr == 0L || vertStartByte < 0 || vertexStrideBytes < 12
                || quadCount <= 0 || quadCount > maxQuads || outIndexPtr == 0L || outIndexCapBytes <= 0) {
            return false;
        }
        return NativeKernels.sortDirect(vertBufPtr, vertStartByte, vertexStrideBytes, quadCount,
                camX, camY, camZ, sortMode, outCentersPtr, outIndexPtr, outIndexCapBytes, indexU32);
    }

    /**
     * 100% zero-copy fused off-heap centers -> AVX2 dist² -> stable radix sort -> direct u16/u32 index emission.
     */
    public static boolean sortQuadCentersDirect(long centersPtr, int quadCount,
                                                float camX, float camY, float camZ, int sortMode,
                                                long outIndexPtr, int outIndexCapBytes, boolean indexU32) {
        int maxQuads = indexU32 ? MAX_DIRECT_QUADS_U32 : MAX_DIRECT_QUADS_U16;
        if (!isSortDirectAvailable() || centersPtr == 0L || quadCount <= 0 || quadCount > maxQuads
                || outIndexPtr == 0L || outIndexCapBytes <= 0) {
            return false;
        }
        return NativeKernels.sortCentersDirect(centersPtr, quadCount, camX, camY, camZ, sortMode,
                outIndexPtr, outIndexCapBytes, indexU32);
    }

    // ============================= SECTION UNPACK & LEGACY ARRAY SORT =============================

    public static <T> boolean tryUnpackMesh(SimpleBitStorage storage, T[] output, Palette<T> palette) {
        if (output == null || output.length != SECTION_SIZE || !localPalette(palette)
                || storage.getClass() != SimpleBitStorage.class || storage.m_13521_() != SECTION_SIZE) {
            return false;
        }
        int bits = storage.m_144604_();
        long[] words = storage.m_13513_();
        if (bits < 4 || bits > 8 || words.length != EXPECTED_WORD_LENGTH[bits]) {
            return false;
        }
        boolean useRuns = NativeKernels.available(NativeKernels.Kernel.MESH) && looksRunHeavy(words, bits);
        // 4-bit dense unpack regressed (0.91x + C2 deopts) and DENSE_MESH is disabled by default in ABI 7.
        boolean useDense = bits >= 5 && palette.getClass() == HashMapPalette.class
                && NativeKernels.available(NativeKernels.Kernel.DENSE_MESH);
        if (!useRuns && !useDense) return false;

        Section section = SECTIONS.get();
        if (section.inUse) {
            return false;
        }
        section.inUse = true;
        try {
            if (!section.ensureInput()) {
                return false;
            }
            section.words.put(0, words);
            if (useRuns && section.ensureRunResult() && NativeKernels.unpack(section.input, section.result, bits)) {
                expandRuns(section.runs, output, palette);
                return true;
            }
            return useDense && unpackDense(section, output, palette, bits);
        } finally {
            section.inUse = false;
        }
    }

    private static <T> void expandRuns(IntBuffer runs, T[] output, Palette<T> palette) {
        int count = runs.get(0);
        int start = 0;
        for (int i = 1; i <= count; i++) {
            int run = runs.get(i);
            int end = run >>> 8;
            Arrays.fill(output, start, end, paletteValue(palette, run & 255));
            start = end;
        }
    }

    private static <T> boolean unpackDense(Section section, T[] output, Palette<T> palette, int bits) {
        if (section.dense == null) section.dense = new Dense();
        Dense dense = section.dense;
        if (!dense.ensureResult()) return false;
        if (!NativeKernels.unpackDense(section.input, dense.result, bits)) return false;
        dense.result.get(0, dense.indices);
        Object[] values = dense.values;
        try {
            for (int i = 0; i < output.length; i++) {
                int index = dense.indices[i] & 255;
                @SuppressWarnings("unchecked") T value = (T) values[index];
                if (value == null) {
                    value = paletteValue(palette, index);
                    values[index] = value;
                }
                output[i] = value;
            }
        } finally {
            Arrays.fill(values, null);
        }
        return true;
    }

    private static <T> T paletteValue(Palette<T> palette, int index) {
        return Objects.requireNonNull(palette.m_5795_(index), "Palette does not contain entry for value in storage");
    }

    private static boolean localPalette(Palette<?> palette) {
        return palette != null && (palette.getClass() == LinearPalette.class || palette.getClass() == HashMapPalette.class);
    }

    private static boolean looksRunHeavy(long[] words, int bits) {
        long mask = RUN_HEAVY_MASK[bits];
        long used = RUN_HEAVY_USED[bits];
        long repeat = RUN_HEAVY_REPEAT[bits];
        int uniform = 0;
        for (int i = 0; i < 16; i++) {
            long word = words[(i * words.length) >>> 4];
            if ((word & used) == (word & mask) * repeat) {
                uniform++;
            }
        }
        return uniform >= 12;
    }

    public static boolean trySortQuads(int[] indices, float[] distances) {
        return trySort(indices, distances, false);
    }

    public static boolean trySortImmediate(int[] indices, float[] distances) {
        return trySort(indices, distances, true);
    }

    private static boolean trySort(int[] indices, float[] distances, boolean primitive) {
        int count = indices.length;
        var kernel = primitive ? NativeKernels.Kernel.IMMEDIATE_SORT : NativeKernels.Kernel.SORT;
        if (count < MIN_QUADS || count > MAX_QUADS || distances == null || distances.length != count
                || !NativeKernels.available(kernel)) {
            return false;
        }
        if (ordered(indices, distances, primitive)) return true;
        Sort sort = SORTS.get();
        if (!sort.ensureCapacity(count)) {
            return false;
        }
        sort.floats.put(0, distances);
        sort.ints.put(count, indices);
        if (!NativeKernels.sort(sort.work, count, primitive)) {
            return false;
        }
        sort.ints.get(count, indices);
        return true;
    }

    private static boolean ordered(int[] indices, float[] distances, boolean primitive) {
        float previous = primitive ? Float.POSITIVE_INFINITY : Float.NaN;
        for (int index : indices) {
            if (index < 0 || index >= distances.length) return false;
            float current = distances[index];
            if (primitive ? !(current <= previous) : Float.compare(current, previous) > 0) return false;
            previous = current;
        }
        return true;
    }

    private static final class Section {
        ByteBuffer input;
        ByteBuffer result;
        LongBuffer words;
        IntBuffer runs;
        Dense dense;
        boolean inUse;

        boolean ensureInput() {
            if (input == null) {
                ByteBuffer next = NativeKernels.tryAllocateDirect(SECTION_SIZE / 8 * Long.BYTES);
                if (next == null) {
                    return false;
                }
                input = next;
                words = next.asLongBuffer();
            }
            return true;
        }

        boolean ensureRunResult() {
            if (result == null) {
                ByteBuffer next = NativeKernels.tryAllocateDirect((1 + MAX_SECTION_RUNS) * Integer.BYTES);
                if (next == null) {
                    return false;
                }
                result = next;
                runs = next.asIntBuffer();
            }
            return true;
        }
    }

    private static final class Dense {
        ByteBuffer result;
        final byte[] indices = new byte[SECTION_SIZE];
        final Object[] values = new Object[256];

        boolean ensureResult() {
            if (result == null) {
                result = NativeKernels.tryAllocateDirect(SECTION_SIZE);
            }
            return result != null;
        }
    }

    private static final class Sort {
        ByteBuffer work;
        FloatBuffer floats;
        IntBuffer ints;

        boolean ensureCapacity(int count) {
            int bytes = count * 4 * Integer.BYTES;
            if (work == null || work.capacity() < bytes) {
                int rounded = Integer.highestOneBit(bytes - 1) << 1;
                int cap = rounded >= bytes ? rounded : bytes;
                ByteBuffer next = NativeKernels.tryAllocateDirect(cap);
                if (next == null && cap > bytes) {
                    next = NativeKernels.tryAllocateDirect(bytes);
                }
                if (next == null) {
                    return false;
                }
                work = next;
                floats = next.asFloatBuffer();
                ints = next.asIntBuffer();
            }
            return true;
        }
    }
}
