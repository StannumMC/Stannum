package io.github.stannummc.stannum.compat.embeddium;

import io.github.stannummc.stannum.compat.OptimizationWarnings;
import io.github.stannummc.stannum.natives.NativeTerrain;
import org.embeddedt.embeddium.impl.util.NativeBuffer;
import org.embeddedt.embeddium.impl.render.chunk.sorting.TranslucentQuadAnalyzer;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * Zero-allocation direct native quad sorting bridge for Embeddium's {@code ChunkBufferSorter.sort}
 * and raw vertex-buffer quad sorting via {@link NativeTerrain#sortQuadCentersDirect} /
 * {@link NativeTerrain#sortQuadsDirect}.
 *
 * <p>Eliminates per-sort {@code new int[quadCount]} and {@code new float[quadCount]} heap arrays,
 * Java distance computation, Java merge sort, and Java index-buffer emission on {@code Level.DYNAMIC}
 * translucent sections by computing squared distances (AVX2), radix-sorting descending, and writing
 * {@code u32} indices directly into {@link NativeBuffer#getDirectBuffer()}.
 */
public final class DirectQuadSortCompat {
    public static final boolean ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.directQuadSort", "true"));
    private static final int MIN_DIRECT_QUADS = Integer.getInteger(
            "stannum.directQuadSortMinQuads", 64);
    private static final int MAX_DIRECT_QUADS = 262_144;
    private static final int MAX_RETAINED_CENTER_QUADS = 32_768;
    private static final boolean LITTLE_ENDIAN = ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN;

    private static final ThreadLocal<CenterWorkspace> CENTERS_WORKSPACE =
            ThreadLocal.withInitial(CenterWorkspace::new);
    private static volatile boolean circuitTripped;

    private DirectQuadSortCompat() {}

    public static boolean isAvailable() {
        return ENABLED && LITTLE_ENDIAN && !circuitTripped && NativeTerrain.isSortDirectAvailable();
    }

    /**
     * Direct replacement prefix for {@code ChunkBufferSorter.sort(NativeBuffer, SortState, float, float, float)}.
     * Handles {@code Level.DYNAMIC} directly into {@code indexBuffer} with zero heap allocation.
     *
     * @return {@code true} if {@code indexBuffer} was completely filled; {@code false} to run Embeddium's path.
     */
    public static boolean trySortChunkBuffer(NativeBuffer indexBuffer,
                                             TranslucentQuadAnalyzer.SortState sortState,
                                             float camX, float camY, float camZ) {
        if (!isAvailable() || indexBuffer == null || sortState == null
                || sortState.level() != TranslucentQuadAnalyzer.Level.DYNAMIC) {
            return false;
        }
        float[] centers = sortState.centers();
        if (centers == null || centers.length < 3 || (centers.length % 3) != 0) {
            return false;
        }
        int quadCount = centers.length / 3;
        if (quadCount < MIN_DIRECT_QUADS || quadCount > MAX_DIRECT_QUADS) {
            return false;
        }
        int requiredBytes = quadCount * 6 * Integer.BYTES;
        // Embeddium rejects both undersized and oversized index buffers.
        if (indexBuffer.getLength() != requiredBytes) return false;
        ByteBuffer outBuf = indexBuffer.getDirectBuffer();
        if (outBuf == null || !outBuf.isDirect() || outBuf.isReadOnly() || outBuf.remaining() < requiredBytes) {
            return false;
        }
        CenterWorkspace ws = CENTERS_WORKSPACE.get();
        if (ws.inUse) {
            return false;
        }
        ws.inUse = true;
        try {
            ByteBuffer staging = ws.acquire(quadCount);
            if (staging == null) {
                return false;
            }
            ws.floats.put(0, centers, 0, centers.length);
            long centersPtr = MemoryUtil.memAddress(staging);
            long outIndexPtr = MemoryUtil.memAddress(outBuf);
            return NativeTerrain.sortQuadCentersDirect(
                    centersPtr, quadCount, camX, camY, camZ,
                    NativeTerrain.SORT_MODE_DISTANCE_SQ,
                    outIndexPtr, requiredBytes, true);
        } catch (RuntimeException | LinkageError failure) {
            trip("DirectQuadSortCompat.trySortChunkBuffer", failure);
            return false;
        } finally {
            ws.inUse = false;
        }
    }

    /**
     * Direct zero-copy quad sort straight from a vertex {@link ByteBuffer} into an index {@link ByteBuffer}.
     */
    public static boolean trySortVertexBufferDirect(ByteBuffer vertBuffer, int vertStartByte,
                                                    int vertexStrideBytes, int quadCount,
                                                    float camX, float camY, float camZ,
                                                    int sortMode, ByteBuffer outIndexBuffer,
                                                    int outIndexByteOffset, boolean indexU32) {
        if (!isAvailable() || vertBuffer == null || !vertBuffer.isDirect()
                || outIndexBuffer == null || !outIndexBuffer.isDirect() || outIndexBuffer.isReadOnly()
                || vertStartByte < 0 || vertexStrideBytes < 12 || outIndexByteOffset < 0
                || quadCount < MIN_DIRECT_QUADS || quadCount > MAX_DIRECT_QUADS) {
            return false;
        }
        if (!indexU32 && quadCount > 16_384) {
            return false;
        }
        long vertEnd = (long) vertStartByte + (long) quadCount * 4L * vertexStrideBytes;
        int indexElemBytes = indexU32 ? Integer.BYTES : Short.BYTES;
        long indexBytes = (long) quadCount * 6L * indexElemBytes;
        if (vertEnd > vertBuffer.remaining() || (long) outIndexByteOffset + indexBytes > outIndexBuffer.limit()) {
            return false;
        }
        try {
            long vertPtr = MemoryUtil.memAddress(vertBuffer);
            long outPtr = MemoryUtil.memAddress(outIndexBuffer, outIndexByteOffset);
            return NativeTerrain.sortQuadsDirect(
                    vertPtr, vertStartByte, vertexStrideBytes, quadCount,
                    camX, camY, camZ, sortMode, outPtr, (int) indexBytes, indexU32);
        } catch (RuntimeException | LinkageError failure) {
            trip("DirectQuadSortCompat.trySortVertexBufferDirect", failure);
            return false;
        }
    }

    private static void trip(String site, Throwable failure) {
        if (!circuitTripped) {
            circuitTripped = true;
            OptimizationWarnings.fallback("directQuadSort", site, failure);
        }
    }

    private static final class CenterWorkspace {
        ByteBuffer bytes;
        FloatBuffer floats;
        boolean inUse;

        ByteBuffer acquire(int quadCount) {
            int requiredBytes = quadCount * 3 * Float.BYTES;
            if (bytes != null && bytes.capacity() >= requiredBytes) {
                return bytes;
            }
            if (quadCount > MAX_RETAINED_CENTER_QUADS) {
                return null;
            }
            int nextCap = Integer.highestOneBit(Math.max(requiredBytes - 1, 1024)) << 1;
            ByteBuffer allocated = io.github.stannummc.stannum.natives.NativeKernels.tryAllocateDirect(nextCap);
            if (allocated == null) return null;
            allocated.order(ByteOrder.LITTLE_ENDIAN);
            this.bytes = allocated;
            this.floats = allocated.asFloatBuffer();
            return allocated;
        }
    }
}
