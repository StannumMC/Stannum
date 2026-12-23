package io.github.stannummc.stannum.compat.embeddium;

import io.github.stannummc.stannum.compat.OptimizationWarnings;
import io.github.stannummc.stannum.natives.NativeTerrain;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Deferred zero-copy AVX2 quad finalizer bridge for Oculus/Mekalus {@code XHFPTerrainVertex}
 * (40-byte stride, 160 bytes/quad) and Embeddium {@code ChunkMeshBufferBuilder}.
 *
 * <p>When active, {@code XHFPTerrainVertex.write} keeps exact float {@code midUV} computation at {@code +20},
 * stores the {@code flipUpcomingNormal} bit (0 or 1) into vertex 3's {@code +28} normal slot
 * ({@code quadBase + 148}), clears {@code flipUpcomingNormal}, and skips per-quad normal/tangent
 * calculation. At {@code ChunkMeshBufferBuilder.slice()}, all deferred quads are finalized in-place
 * via {@link NativeTerrain#finalizeXhfTerrainQuads(long, int, int, int)}. If native finalization
 * fails or trips mid-section, a bit-exact Java fallback immediately finalizes the pending range so
 * no quad is ever left unfinalized.
 */
public final class XhfpTerrainBatchCompat {
    public static final boolean ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.xhfpDeferredBatch", "true"));
    public static final int XHFP_STRIDE = 40;
    private static final int QUAD_BYTES = XHFP_STRIDE * 4;
    private static final boolean LITTLE_ENDIAN = ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN;
    private static final float POS_SCALE = 4.8828125E-4f;
    private static final float POS_OFFSET = 8.0f;
    private static final float UV_SCALE = 3.0517578E-5f;

    private static volatile boolean circuitTripped;

    private XhfpTerrainBatchCompat() {}

    public interface DeferredXhfpEncoder {
        void stannum$setDeferFinalize(boolean defer);

        boolean stannum$isDeferFinalize();
    }

    public static boolean isAvailable() {
        return ENABLED && LITTLE_ENDIAN && !circuitTripped && NativeTerrain.isXhfpAvailable();
    }

    /** Called at {@code ChunkMeshBufferBuilder.start(int)} to lock deferred mode for the whole section. */
    public static void onStart(Object encoder, int stride) {
        if (encoder instanceof DeferredXhfpEncoder deferred) {
            deferred.stannum$setDeferFinalize(stride == XHFP_STRIDE && isAvailable());
        }
    }

    /**
     * Called at {@code ChunkMeshBufferBuilder.slice()} right before {@code MemoryUtil.memSlice}.
     * Finalizes {@code [finalizedVertices .. (count & ~3))} in-place and returns the updated watermark.
     */
    public static int flushOnSlice(Object encoder, ByteBuffer buffer, int stride, int finalizedVertices, int count) {
        if (!(encoder instanceof DeferredXhfpEncoder deferred) || !deferred.stannum$isDeferFinalize()) {
            return count;
        }
        int completeEnd = count & ~3;
        if (completeEnd <= finalizedVertices || finalizedVertices < 0 || (finalizedVertices & 3) != 0) {
            return finalizedVertices;
        }
        if (stride != XHFP_STRIDE || buffer == null || !buffer.isDirect()) {
            return finalizedVertices;
        }
        int quadCount = (completeEnd - finalizedVertices) >>> 2;
        long startByteLong = (long) finalizedVertices * XHFP_STRIDE;
        long requiredEnd = startByteLong + (long) quadCount * QUAD_BYTES;
        int capacity = buffer.capacity();
        if (startByteLong < 0L || requiredEnd > capacity) {
            trip("XhfpTerrainBatchCompat.bounds", new IllegalStateException(
                    "Invalid XHFP range start=" + startByteLong + " end=" + requiredEnd + " cap=" + capacity));
            return finalizedVertices;
        }
        long bufAddr = MemoryUtil.memAddress(buffer);
        int startByte = (int) startByteLong;
        boolean finalizedNative = false;
        if (!circuitTripped) {
            try {
                finalizedNative = NativeTerrain.finalizeXhfTerrainQuads(bufAddr, capacity, startByte, quadCount);
            } catch (Throwable failure) {
                trip("XhfpTerrainBatchCompat.native", failure);
            }
        }
        if (!finalizedNative) {
            // Quads in this section were already written with deferred flipUpcomingNormal markers:
            // finalize them in pure Java so zero quads ever escape with uncomputed normals/tangents.
            finalizeJavaFallback(bufAddr, capacity, startByte, quadCount);
        }
        return completeEnd;
    }

    /**
     * Pure-Java exact replica of {@code XHFPTerrainVertex}'s normal + tangent finalization for
     * deferred 40B quads (used on circuit-breaker fallback and offline parity tests).
     */
    public static void finalizeJavaFallback(long bufAddr, int bufCapBytes, int startByte, int quadCount) {
        if (bufAddr == 0L || startByte < 0 || quadCount <= 0) {
            return;
        }
        long endByte = (long) startByte + (long) quadCount * QUAD_BYTES;
        if (endByte > bufCapBytes) {
            throw new IllegalArgumentException("XHFP fallback out of bounds: end=" + endByte + " cap=" + bufCapBytes);
        }
        long quadBase = bufAddr + startByte;
        for (int q = 0; q < quadCount; q++, quadBase += QUAD_BYTES) {
            long v0 = quadBase;
            long v1 = quadBase + 40L;
            long v2 = quadBase + 80L;
            long v3 = quadBase + 120L;

            float x0 = decodePos(MemoryUtil.memGetShort(v0));
            float y0 = decodePos(MemoryUtil.memGetShort(v0 + 2L));
            float z0 = decodePos(MemoryUtil.memGetShort(v0 + 4L));
            float u0 = decodeUv(MemoryUtil.memGetShort(v0 + 12L));
            float t0 = decodeUv(MemoryUtil.memGetShort(v0 + 14L));

            float x1 = decodePos(MemoryUtil.memGetShort(v1));
            float y1 = decodePos(MemoryUtil.memGetShort(v1 + 2L));
            float z1 = decodePos(MemoryUtil.memGetShort(v1 + 4L));
            float u1 = decodeUv(MemoryUtil.memGetShort(v1 + 12L));
            float t1 = decodeUv(MemoryUtil.memGetShort(v1 + 14L));

            float x2 = decodePos(MemoryUtil.memGetShort(v2));
            float y2 = decodePos(MemoryUtil.memGetShort(v2 + 2L));
            float z2 = decodePos(MemoryUtil.memGetShort(v2 + 4L));
            float u2 = decodeUv(MemoryUtil.memGetShort(v2 + 12L));
            float t2 = decodeUv(MemoryUtil.memGetShort(v2 + 14L));

            float x3 = decodePos(MemoryUtil.memGetShort(v3));
            float y3 = decodePos(MemoryUtil.memGetShort(v3 + 2L));
            float z3 = decodePos(MemoryUtil.memGetShort(v3 + 4L));

            boolean flipped = (MemoryUtil.memGetInt(v3 + 28L) & 1) != 0;
            float dx1;
            float dy1;
            float dz1;
            float dx2;
            float dy2;
            float dz2;
            if (flipped) {
                dx1 = x1 - x3;
                dy1 = y1 - y3;
                dz1 = z1 - z3;
                dx2 = x0 - x2;
                dy2 = y0 - y2;
                dz2 = z0 - z2;
            } else {
                dx1 = x2 - x0;
                dy1 = y2 - y0;
                dz1 = z2 - z0;
                dx2 = x3 - x1;
                dy2 = y3 - y1;
                dz2 = z3 - z1;
            }
            float nx = dy1 * dz2 - dz1 * dy2;
            float ny = dz1 * dx2 - dx1 * dz2;
            float nz = dx1 * dy2 - dy1 * dx2;
            float normLen = (float) Math.sqrt((double) (nx * nx + ny * ny + nz * nz));
            if (normLen != 0.0f) {
                nx /= normLen;
                ny /= normLen;
                nz /= normLen;
            }

            int packedNormal = packNormI8(nx, ny, nz, 0.0f);
            int packedTangent = computeTangent(nx, ny, nz,
                    x0, y0, z0, u0, t0,
                    x1, y1, z1, u1, t1,
                    x2, y2, z2, u2, t2);

            MemoryUtil.memPutInt(v0 + 28L, packedNormal);
            MemoryUtil.memPutInt(v1 + 28L, packedNormal);
            MemoryUtil.memPutInt(v2 + 28L, packedNormal);
            MemoryUtil.memPutInt(v3 + 28L, packedNormal);

            MemoryUtil.memPutInt(v0 + 24L, packedTangent);
            MemoryUtil.memPutInt(v1 + 24L, packedTangent);
            MemoryUtil.memPutInt(v2 + 24L, packedTangent);
            MemoryUtil.memPutInt(v3 + 24L, packedTangent);
        }
    }

    private static float decodePos(short raw) {
        return (raw & 0xFFFF) * POS_SCALE - POS_OFFSET;
    }

    private static float decodeUv(short raw) {
        return (raw & 0xFFFF) * UV_SCALE;
    }

    private static int packNormI8(float x, float y, float z, float w) {
        return (((int) (x * 127.0f)) & 0xFF)
                | ((((int) (y * 127.0f)) & 0xFF) << 8)
                | ((((int) (z * 127.0f)) & 0xFF) << 16)
                | ((((int) (w * 127.0f)) & 0xFF) << 24);
    }

    private static int computeTangent(float normalX, float normalY, float normalZ,
                                      float x0, float y0, float z0, float u0, float v0,
                                      float x1, float y1, float z1, float u1, float v1,
                                      float x2, float y2, float z2, float u2, float v2) {
        float edge1x = x1 - x0;
        float edge1y = y1 - y0;
        float edge1z = z1 - z0;
        float edge2x = x2 - x0;
        float edge2y = y2 - y0;
        float edge2z = z2 - z0;
        float deltaU1 = u1 - u0;
        float deltaV1 = v1 - v0;
        float deltaU2 = u2 - u0;
        float deltaV2 = v2 - v0;
        float fdenom = deltaU1 * deltaV2 - deltaU2 * deltaV1;
        float f = ((double) fdenom == 0.0) ? 1.0f : 1.0f / fdenom;

        float tangentx = f * (deltaV2 * edge1x - deltaV1 * edge2x);
        float tangenty = f * (deltaV2 * edge1y - deltaV1 * edge2y);
        float tangentz = f * (deltaV2 * edge1z - deltaV1 * edge2z);
        float tcoeff = rsqrt(tangentx * tangentx + tangenty * tangenty + tangentz * tangentz);
        tangentx *= tcoeff;
        tangenty *= tcoeff;
        tangentz *= tcoeff;

        float bitangentx = f * (-deltaU2 * edge1x + deltaU1 * edge2x);
        float bitangenty = f * (-deltaU2 * edge1y + deltaU1 * edge2y);
        float bitangentz = f * (-deltaU2 * edge1z + deltaU1 * edge2z);
        float bcoeff = rsqrt(bitangentx * bitangentx + bitangenty * bitangenty + bitangentz * bitangentz);
        bitangentx *= bcoeff;
        bitangenty *= bcoeff;
        bitangentz *= bcoeff;

        float pbitangentx = tangenty * normalZ - tangentz * normalY;
        float pbitangenty = tangentz * normalX - tangentx * normalZ;
        float pbitangentz = tangentx * normalY - tangenty * normalX;

        float dot = bitangentx * pbitangentx + bitangenty * pbitangenty + bitangentz * pbitangentz;
        float tangentW = dot < 0.0f ? -1.0f : 1.0f;
        return packNormI8(tangentx, tangenty, tangentz, tangentW);
    }

    private static float rsqrt(float value) {
        if (value == 0.0f) {
            return 1.0f;
        }
        return (float) (1.0 / Math.sqrt((double) value));
    }

    private static void trip(String site, Throwable failure) {
        if (!circuitTripped) {
            circuitTripped = true;
            OptimizationWarnings.fallback("xhfpDeferredBatch", site, failure);
        }
    }
}
