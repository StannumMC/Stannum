package io.github.stannummc.stannum.natives;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryUtil;

import java.lang.ref.Cleaner;
import java.lang.ref.Reference;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Persistent off-heap geometry arena + unified AVX2+FMA entity vertex emitter (ABI 7).
 * Immutable model geometry is baked once into SoA off-heap memory at model load and drawn
 * with zero per-frame float[] copies into 56B Iris Entity, 36B Vanilla NEW_ENTITY, and 20B glint buffers.
 */
public final class NativeEntityArena {
    public static final int FORMAT_IRIS_ENTITY_56 = 0;
    public static final int FORMAT_IRIS_ENTITY_56_FOIL_20 = 1;
    public static final int FORMAT_VANILLA_ENTITY_36 = 2;
    public static final int FORMAT_VANILLA_ENTITY_36_FOIL_20 = 3;
    public static final int FLAG_JOML_FMA = 1 << 8;
    public static final int DRAW_CMD_BYTES = 128;

    private static final int BLOB_MAGIC = 0x474D514C; // 'LQMG'
    private static final int BLOB_VERSION = 1;
    private static final int CHUNK_SHARED_CUBE = 1;
    private static final int CHUNK_EXPANDED_QUADS = 2;

    // TacZ PackedTacZGeometry constants
    private static final int TACZ_MAX_CORNERS = 9;
    private static final int TACZ_SHARED_HEADER_AND_CORNERS = 1 + TACZ_MAX_CORNERS * 3; // 28
    private static final int TACZ_SHARED_FACE_FLOATS = 12;
    private static final int TACZ_MIN_SHARED_LEN = TACZ_SHARED_HEADER_AND_CORNERS + TACZ_SHARED_FACE_FLOATS; // 40
    private static final int TACZ_MAX_SHARED_LEN = TACZ_SHARED_HEADER_AND_CORNERS + 6 * TACZ_SHARED_FACE_FLOATS; // 100
    private static final int TACZ_EXPANDED_FACE_FLOATS = 23;

    // Citadel / LLibrary 96-float cube layout
    private static final int CITADEL_TOTAL_FLOATS = 96;
    private static final int CITADEL_CORNER_FLOATS = 24;
    private static final int CITADEL_FACES = 6;
    private static final int CITADEL_FACE_FLOATS = 12;

    private static final boolean JOML_FUSES = org.joml.Math.fma(4097.0f, 4097.0f, -16_785_408.0f) == 1.0f;
    private static final int FMA_BIT = JOML_FUSES ? FLAG_JOML_FMA : 0;

    private NativeEntityArena() {}

    public static boolean isAvailable() {
        return NativeKernels.available(NativeKernels.Kernel.ENTITY_ARENA);
    }

    public static final class GeometryHandle implements AutoCloseable {
        private final long nativeHandle;
        private final int vertexCount;
        private final int byteSize;
        private final State state;
        private final Cleaner.Cleanable cleanable;

        private GeometryHandle(long nativeHandle, int vertexCount, int byteSize) {
            this.nativeHandle = nativeHandle;
            this.vertexCount = vertexCount;
            this.byteSize = byteSize;
            this.state = new State(nativeHandle);
            this.cleanable = NativeKernels.registerHandle(this, state);
        }

        public long nativeHandle() {
            return state.freed.get() ? 0L : nativeHandle;
        }

        public int vertexCount() {
            return vertexCount;
        }

        public int byteSize() {
            return byteSize;
        }

        public boolean isValid() {
            return nativeHandle > 0L && !state.freed.get();
        }

        @Override
        public void close() {
            cleanable.clean();
        }

        private static final class State implements Runnable {
            private final long handle;
            private final AtomicBoolean freed = new AtomicBoolean();

            private State(long handle) {
                this.handle = handle;
            }

            @Override
            public void run() {
                if (freed.compareAndSet(false, true)) {
                    NativeKernels.freeGeometryHandle(handle);
                }
            }
        }
    }

    // ============================= UPLOAD API =============================

    public static GeometryHandle uploadRawArenaBlob(long srcPtr, int byteLen) {
        if (!isAvailable() || srcPtr == 0L || byteLen <= 16) {
            return null;
        }
        long handle = NativeKernels.allocGeometryHandle(srcPtr, byteLen);
        if (handle <= 0L) {
            return null;
        }
        int verts = NativeKernels.queryGeometryVertices(handle);
        if (verts <= 0) {
            NativeKernels.freeGeometryHandle(handle);
            return null;
        }
        return new GeometryHandle(handle, verts, byteLen);
    }

    /**
     * Uploads a TacZ BedrockPart's packed cubes (supporting BOTH shared 40..100f and expanded 23*N arrays).
     */
    public static GeometryHandle uploadTacZPart(float[][] packedCubes) {
        if (!isAvailable() || packedCubes == null || packedCubes.length == 0) {
            return null;
        }
        int chunkCount = 0;
        int totalVertices = 0;
        int byteSize = 16; // header

        for (float[] geom : packedCubes) {
            if (geom == null || geom.length == 0) {
                continue;
            }
            int len = geom.length;
            if (isTacZShared(len)) {
                int cornerCount = (int) geom[0];
                int faceCount = (len - TACZ_SHARED_HEADER_AND_CORNERS) / TACZ_SHARED_FACE_FLOATS;
                if (cornerCount < 1 || cornerCount > TACZ_MAX_CORNERS || faceCount < 1 || faceCount > 6) {
                    return null;
                }
                chunkCount++;
                totalVertices += faceCount * 4;
                byteSize += 12 + cornerCount * 12 + faceCount * 48;
            } else if (len % TACZ_EXPANDED_FACE_FLOATS == 0) {
                int quads = len / TACZ_EXPANDED_FACE_FLOATS;
                if (quads <= 0) {
                    continue;
                }
                chunkCount++;
                totalVertices += quads * 4;
                byteSize += 8 + quads * 92;
            } else {
                return null;
            }
        }
        if (chunkCount == 0 || totalVertices == 0) {
            return null;
        }

        ByteBuffer blob = NativeKernels.tryAllocateDirect(byteSize);
        if (blob == null) {
            return null;
        }
        blob.putInt(BLOB_MAGIC);
        blob.putInt(BLOB_VERSION);
        blob.putInt(chunkCount);
        blob.putInt(totalVertices);

        for (float[] geom : packedCubes) {
            if (geom == null || geom.length == 0) {
                continue;
            }
            int len = geom.length;
            if (isTacZShared(len)) {
                int cornerCount = (int) geom[0];
                int cornerStart = len - TACZ_MAX_CORNERS * 3;
                int faceCount = (cornerStart - 1) / TACZ_SHARED_FACE_FLOATS;
                blob.putInt(CHUNK_SHARED_CUBE);
                blob.putInt(cornerCount);
                blob.putInt(faceCount);
                for (int c = 0; c < cornerCount; c++) {
                    int off = cornerStart + c * 3;
                    blob.putFloat(geom[off]).putFloat(geom[off + 1]).putFloat(geom[off + 2]);
                }
                for (int f = 0; f < faceCount; f++) {
                    int off = 1 + f * TACZ_SHARED_FACE_FLOATS;
                    blob.putFloat(geom[off]).putFloat(geom[off + 1]).putFloat(geom[off + 2]);
                    // TacZ stores packed indices as exact float value `(float) (indices | normalAxis<<16)`
                    int packed = (int) geom[off + 3];
                    blob.putInt(packed & 0xFFFF);
                    for (int k = 4; k < 12; k++) {
                        blob.putFloat(geom[off + k]);
                    }
                }
            } else {
                int quads = len / TACZ_EXPANDED_FACE_FLOATS;
                blob.putInt(CHUNK_EXPANDED_QUADS);
                blob.putInt(quads);
                for (float v : geom) {
                    blob.putFloat(v);
                }
            }
        }
        return finishUpload(blob, totalVertices);
    }

    /**
     * Uploads a Citadel / Lionfish / LLibrary part's packed 96-float cubes
     * (`0..23` 8 corners XYZ, `24..95` 6×12 faces with `Float.floatToRawIntBits(geom[face+3])` indices).
     */
    public static GeometryHandle uploadCitadelPart(float[][] packedCubes) {
        if (!isAvailable() || packedCubes == null || packedCubes.length == 0) {
            return null;
        }
        int chunkCount = 0;
        for (float[] geom : packedCubes) {
            if (geom == null || geom.length == 0) {
                continue;
            }
            if (geom.length != CITADEL_TOTAL_FLOATS) {
                return null;
            }
            chunkCount++;
        }
        if (chunkCount == 0) {
            return null;
        }
        int totalVertices = chunkCount * CITADEL_FACES * 4;
        int chunkBytes = 12 + CITADEL_CORNER_FLOATS * 4 + CITADEL_FACES * 48; // 396 bytes per cube
        long byteSizeL = 16L + (long) chunkCount * chunkBytes;
        if (byteSizeL > Integer.MAX_VALUE) {
            return null;
        }

        ByteBuffer blob = NativeKernels.tryAllocateDirect((int) byteSizeL);
        if (blob == null) {
            return null;
        }
        blob.putInt(BLOB_MAGIC);
        blob.putInt(BLOB_VERSION);
        blob.putInt(chunkCount);
        blob.putInt(totalVertices);

        for (float[] geom : packedCubes) {
            if (geom == null || geom.length == 0) {
                continue;
            }
            blob.putInt(CHUNK_SHARED_CUBE);
            blob.putInt(8);
            blob.putInt(CITADEL_FACES);
            for (int c = 0; c < CITADEL_CORNER_FLOATS; c++) {
                blob.putFloat(geom[c]);
            }
            for (int f = 0; f < CITADEL_FACES; f++) {
                int off = CITADEL_CORNER_FLOATS + f * CITADEL_FACE_FLOATS;
                blob.putFloat(geom[off]).putFloat(geom[off + 1]).putFloat(geom[off + 2]);
                int packed = Float.floatToRawIntBits(geom[off + 3]);
                blob.putInt(packed & 0xFFFF);
                for (int k = 4; k < 12; k++) {
                    blob.putFloat(geom[off + k]);
                }
            }
        }
        return finishUpload(blob, totalVertices);
    }

    /**
     * Direct zero-intermediate-copy upload of {@code quadCount} expanded quads
     * ({@code 23} floats per quad: {@code [nx, ny, nz, x0,y0,z0,u0,v0, x1,y1,z1,u1,v1, x2,y2,z2,u2,v2, x3,y3,z3,u3,v3]}),
     * ideal for GeckoLib {@code GeoBone} / {@code GeoCube} lists.
     */
    public static GeometryHandle uploadExpandedPart(float[] quadData23f, int quadCount) {
        if (!isAvailable() || quadData23f == null || quadCount <= 0 || quadCount > 16_384
                || quadData23f.length < quadCount * 23) {
            return null;
        }
        int totalVertices = quadCount * 4;
        int byteSize = 16 + 8 + quadCount * 92;
        ByteBuffer blob = NativeKernels.tryAllocateDirect(byteSize);
        if (blob == null) {
            return null;
        }
        blob.putInt(BLOB_MAGIC);
        blob.putInt(BLOB_VERSION);
        blob.putInt(1);
        blob.putInt(totalVertices);
        blob.putInt(CHUNK_EXPANDED_QUADS);
        blob.putInt(quadCount);
        int floats = quadCount * 23;
        for (int i = 0; i < floats; i++) {
            blob.putFloat(quadData23f[i]);
        }
        return finishUpload(blob, totalVertices);
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private final List<Object> chunks = new ArrayList<>();
        private int totalVertices;
        private int byteSize = 16;

        private Builder() {}

        public Builder addSharedCube(float[] cornersXYZ, int cornerCount,
                                     float[] faceNormalsXYZ, int[] faceCornerIndicesPacked,
                                     float[] faceUVs8, int faceCount) {
            if (cornerCount < 1 || cornerCount > 9 || faceCount < 1 || faceCount > 6
                    || cornersXYZ == null || cornersXYZ.length < cornerCount * 3
                    || faceNormalsXYZ == null || faceNormalsXYZ.length < faceCount * 3
                    || faceCornerIndicesPacked == null || faceCornerIndicesPacked.length < faceCount
                    || faceUVs8 == null || faceUVs8.length < faceCount * 8) {
                throw new IllegalArgumentException("Invalid shared cube parameters");
            }
            chunks.add(new SharedChunk(cornersXYZ.clone(), cornerCount,
                    faceNormalsXYZ.clone(), faceCornerIndicesPacked.clone(), faceUVs8.clone(), faceCount));
            totalVertices += faceCount * 4;
            byteSize += 12 + cornerCount * 12 + faceCount * 48;
            return this;
        }

        public Builder addExpandedQuads(float[] quadData23f, int quadCount) {
            if (quadCount <= 0 || quadData23f == null || quadData23f.length < quadCount * 23) {
                throw new IllegalArgumentException("Invalid expanded quad parameters");
            }
            float[] copy = new float[quadCount * 23];
            System.arraycopy(quadData23f, 0, copy, 0, copy.length);
            chunks.add(new ExpandedChunk(copy, quadCount));
            totalVertices += quadCount * 4;
            byteSize += 8 + quadCount * 92;
            return this;
        }

        public GeometryHandle build() {
            if (!isAvailable() || chunks.isEmpty() || totalVertices == 0) {
                return null;
            }
            ByteBuffer blob = NativeKernels.tryAllocateDirect(byteSize);
            if (blob == null) {
                return null;
            }
            blob.putInt(BLOB_MAGIC);
            blob.putInt(BLOB_VERSION);
            blob.putInt(chunks.size());
            blob.putInt(totalVertices);
            for (Object chunk : chunks) {
                if (chunk instanceof SharedChunk sc) {
                    blob.putInt(CHUNK_SHARED_CUBE);
                    blob.putInt(sc.cornerCount);
                    blob.putInt(sc.faceCount);
                    for (int i = 0; i < sc.cornerCount * 3; i++) {
                        blob.putFloat(sc.corners[i]);
                    }
                    for (int f = 0; f < sc.faceCount; f++) {
                        blob.putFloat(sc.normals[f * 3])
                                .putFloat(sc.normals[f * 3 + 1])
                                .putFloat(sc.normals[f * 3 + 2]);
                        blob.putInt(sc.indices[f] & 0xFFFF);
                        for (int k = 0; k < 8; k++) {
                            blob.putFloat(sc.uvs[f * 8 + k]);
                        }
                    }
                } else if (chunk instanceof ExpandedChunk ec) {
                    blob.putInt(CHUNK_EXPANDED_QUADS);
                    blob.putInt(ec.quadCount);
                    for (float v : ec.data) {
                        blob.putFloat(v);
                    }
                }
            }
            return finishUpload(blob, totalVertices);
        }

        private record SharedChunk(float[] corners, int cornerCount, float[] normals,
                                   int[] indices, float[] uvs, int faceCount) {}
        private record ExpandedChunk(float[] data, int quadCount) {}
    }

    private static GeometryHandle finishUpload(ByteBuffer blob, int expectedVertices) {
        int len = blob.position();
        long addr = MemoryUtil.memAddress0(blob);
        long handle = NativeKernels.allocGeometryHandle(addr, len);
        Reference.reachabilityFence(blob);
        if (handle <= 0L) {
            return null;
        }
        return new GeometryHandle(handle, expectedVertices, len);
    }

    private static boolean isTacZShared(int len) {
        return len >= TACZ_MIN_SHARED_LEN
                && len <= TACZ_MAX_SHARED_LEN
                && (len - TACZ_SHARED_HEADER_AND_CORNERS) % TACZ_SHARED_FACE_FLOATS == 0;
    }

    // ============================= SINGLE-PART ZERO-COPY DRAW =============================

    public static boolean writeShader56(GeometryHandle handle, Matrix4f posMat,
                                        long outVertPtr, int outCapBytes,
                                        int color, int overlay, int light, int entityIds, short item) {
        if (handle == null || !handle.isValid() || posMat == null || !isAvailable()) {
            return false;
        }
        try {
            return NativeKernels.writePart56(
                    handle.nativeHandle(),
                    posMat.m00(), posMat.m10(), posMat.m20(), posMat.m30(),
                    posMat.m01(), posMat.m11(), posMat.m21(), posMat.m31(),
                    posMat.m02(), posMat.m12(), posMat.m22(), posMat.m32(),
                    outVertPtr, outCapBytes, 0L, 0,
                    color, overlay, light, entityIds, item,
                    FORMAT_IRIS_ENTITY_56 | FMA_BIT);
        } finally {
            Reference.reachabilityFence(handle);
        }
    }

    public static boolean writeShader56Foil(GeometryHandle handle, Matrix4f posMat,
                                            long outVertPtr, int outCapBytes,
                                            long foilVertPtr, int foilCapBytes,
                                            int color, int overlay, int light, int entityIds, short item) {
        if (handle == null || !handle.isValid() || posMat == null || !isAvailable()) {
            return false;
        }
        try {
            return NativeKernels.writePart56(
                    handle.nativeHandle(),
                    posMat.m00(), posMat.m10(), posMat.m20(), posMat.m30(),
                    posMat.m01(), posMat.m11(), posMat.m21(), posMat.m31(),
                    posMat.m02(), posMat.m12(), posMat.m22(), posMat.m32(),
                    outVertPtr, outCapBytes, foilVertPtr, foilCapBytes,
                    color, overlay, light, entityIds, item,
                    FORMAT_IRIS_ENTITY_56_FOIL_20 | FMA_BIT);
        } finally {
            Reference.reachabilityFence(handle);
        }
    }

    public static boolean writeVanilla36(GeometryHandle handle, Matrix4f posMat, Matrix3f normalMat,
                                         long outVertPtr, int outCapBytes,
                                         int color, int overlay, int light) {
        if (handle == null || !handle.isValid() || posMat == null || normalMat == null || !isAvailable()) {
            return false;
        }
        try {
            return NativeKernels.writePart36(
                    handle.nativeHandle(),
                    posMat.m00(), posMat.m10(), posMat.m20(), posMat.m30(),
                    posMat.m01(), posMat.m11(), posMat.m21(), posMat.m31(),
                    posMat.m02(), posMat.m12(), posMat.m22(), posMat.m32(),
                    normalMat.m00(), normalMat.m10(), normalMat.m20(),
                    normalMat.m01(), normalMat.m11(), normalMat.m21(),
                    normalMat.m02(), normalMat.m12(), normalMat.m22(),
                    outVertPtr, outCapBytes, 0L, 0,
                    color, overlay, light,
                    FORMAT_VANILLA_ENTITY_36 | FMA_BIT);
        } finally {
            Reference.reachabilityFence(handle);
        }
    }

    public static boolean writeVanilla36Foil(GeometryHandle handle, Matrix4f posMat, Matrix3f normalMat,
                                             long outVertPtr, int outCapBytes,
                                             long foilVertPtr, int foilCapBytes,
                                             int color, int overlay, int light) {
        if (handle == null || !handle.isValid() || posMat == null || normalMat == null || !isAvailable()) {
            return false;
        }
        try {
            return NativeKernels.writePart36(
                    handle.nativeHandle(),
                    posMat.m00(), posMat.m10(), posMat.m20(), posMat.m30(),
                    posMat.m01(), posMat.m11(), posMat.m21(), posMat.m31(),
                    posMat.m02(), posMat.m12(), posMat.m22(), posMat.m32(),
                    normalMat.m00(), normalMat.m10(), normalMat.m20(),
                    normalMat.m01(), normalMat.m11(), normalMat.m21(),
                    normalMat.m02(), normalMat.m12(), normalMat.m22(),
                    outVertPtr, outCapBytes, foilVertPtr, foilCapBytes,
                    color, overlay, light,
                    FORMAT_VANILLA_ENTITY_36_FOIL_20 | FMA_BIT);
        } finally {
            Reference.reachabilityFence(handle);
        }
    }

    // ============================= MULTI-PART BATCH DRAW =============================

    /**
     * Writes one 128-byte DrawCommand into an off-heap command buffer at {@code cmdAddr}.
     * Caller MUST keep all {@link GeometryHandle} instances strongly reachable until {@link #writeEntityBatch} returns.
     */
    public static void putCommand(long cmdAddr, GeometryHandle handle,
                                  Matrix4f posMat, Matrix3f normalMat,
                                  int color, int overlay, int light,
                                  int entityIds, short item, int vertexOffset) {
        MemoryUtil.memPutLong(cmdAddr, handle.nativeHandle());
        MemoryUtil.memPutFloat(cmdAddr + 8L, posMat.m00());
        MemoryUtil.memPutFloat(cmdAddr + 12L, posMat.m10());
        MemoryUtil.memPutFloat(cmdAddr + 16L, posMat.m20());
        MemoryUtil.memPutFloat(cmdAddr + 20L, posMat.m30());
        MemoryUtil.memPutFloat(cmdAddr + 24L, posMat.m01());
        MemoryUtil.memPutFloat(cmdAddr + 28L, posMat.m11());
        MemoryUtil.memPutFloat(cmdAddr + 32L, posMat.m21());
        MemoryUtil.memPutFloat(cmdAddr + 36L, posMat.m31());
        MemoryUtil.memPutFloat(cmdAddr + 40L, posMat.m02());
        MemoryUtil.memPutFloat(cmdAddr + 44L, posMat.m12());
        MemoryUtil.memPutFloat(cmdAddr + 48L, posMat.m22());
        MemoryUtil.memPutFloat(cmdAddr + 52L, posMat.m32());
        if (normalMat != null) {
            MemoryUtil.memPutFloat(cmdAddr + 56L, normalMat.m00());
            MemoryUtil.memPutFloat(cmdAddr + 60L, normalMat.m10());
            MemoryUtil.memPutFloat(cmdAddr + 64L, normalMat.m20());
            MemoryUtil.memPutFloat(cmdAddr + 68L, normalMat.m01());
            MemoryUtil.memPutFloat(cmdAddr + 72L, normalMat.m11());
            MemoryUtil.memPutFloat(cmdAddr + 76L, normalMat.m21());
            MemoryUtil.memPutFloat(cmdAddr + 80L, normalMat.m02());
            MemoryUtil.memPutFloat(cmdAddr + 84L, normalMat.m12());
            MemoryUtil.memPutFloat(cmdAddr + 88L, normalMat.m22());
        }
        MemoryUtil.memPutInt(cmdAddr + 92L, color);
        MemoryUtil.memPutInt(cmdAddr + 96L, overlay);
        MemoryUtil.memPutInt(cmdAddr + 100L, light);
        MemoryUtil.memPutInt(cmdAddr + 104L, entityIds);
        MemoryUtil.memPutShort(cmdAddr + 108L, item);
        MemoryUtil.memPutShort(cmdAddr + 110L, (short) 0);
        MemoryUtil.memPutInt(cmdAddr + 112L, vertexOffset);
    }

    /**
     * Executes {@code cmdCount} 128-byte DrawCommands in a single JNI call.
     * Automatically applies {@link #FLAG_JOML_FMA} if JOML fuses FMA unless the caller explicitly passed flags.
     * Returns total vertices written (&gt;= 0), or &lt; 0 on fallback/error.
     */
    public static int writeEntityBatch(long cmdPtr, int cmdCount,
                                       long outVertPtr, int outCapBytes,
                                       long foilVertPtr, int foilCapBytes,
                                       int formatFlags) {
        if (!isAvailable() || cmdPtr == 0L || cmdCount <= 0 || outVertPtr == 0L || outCapBytes <= 0) {
            return -1;
        }
        int effectiveFlags = (formatFlags & FLAG_JOML_FMA) != 0 ? formatFlags : (formatFlags | FMA_BIT);
        return NativeKernels.writeBatch(cmdPtr, cmdCount, outVertPtr, outCapBytes,
                foilVertPtr, foilCapBytes, effectiveFlags);
    }
}
