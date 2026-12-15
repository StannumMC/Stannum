package io.github.stannummc.stannum.resources;

import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;

/**
 * Bit-exact direct off-heap quad writer for 56-byte {@code IrisVertexFormats.ENTITY}
 * (Main Pass &amp; Shadow Pass) and 20-byte {@code DefaultVertexFormat.POSITION_TEX} (glint).
 *
 * <p>Exact 56-byte {@code IrisVertexFormats.ENTITY} vertex layout (little-endian):
 * <ul>
 *   <li>{@code +0..11}: Position ({@code float x, y, z})</li>
 *   <li>{@code +12..15}: Color ({@code ubyte r, g, b, a}, packed as {@code ColorABGR})</li>
 *   <li>{@code +16..23}: UV0 ({@code float u, v})</li>
 *   <li>{@code +24..27}: UV1 / Overlay ({@code short u, v}, packed as {@code int overlay})</li>
 *   <li>{@code +28..31}: UV2 / Light ({@code short u, v}, packed as {@code int light})</li>
 *   <li>{@code +32..35}: Normal + 1B Padding ({@code NormI8.pack(nx, ny, nz, 0.0f)} overwritten from face normal on QUADS)</li>
 *   <li>{@code +36..41}: {@code iris_Entity} ({@code short entity, short blockEntity, short item})</li>
 *   <li>{@code +42..49}: {@code mc_midTexCoord} ({@code float midU, midV})</li>
 *   <li>{@code +50..53}: {@code at_tangent} ({@code NormI8.pack(tx, ty, tz, w)} from {@code NormalHelper.computeTangent})</li>
 *   <li>{@code +54..55}: {@code Padding2} ({@code short}, untouched to match {@code MixinBufferBuilder})</li>
 * </ul>
 */
public final class ShaderEntityQuadWriter {
    public static final int ENTITY_STRIDE = 56;
    public static final int POSITION_TEX_STRIDE = 20;

    private static final int POSITION_COMPONENTS = 3;
    private static final int CITADEL_CORNER_FLOATS = 24;
    private static final int CITADEL_FACE_FLOATS = 12;
    private static final int CITADEL_TOTAL_FLOATS = 96;

    private static final int TACZ_NORMAL_COMPONENTS = 3;
    private static final int TACZ_SHARED_FACE_COMPONENTS = 12;
    private static final int TACZ_EXPANDED_FACE_COMPONENTS = 23;

    private ShaderEntityQuadWriter() {}

    public static long writeQuad(long dest,
                                 float x0, float y0, float z0, float u0, float v0,
                                 float x1, float y1, float z1, float u1, float v1,
                                 float x2, float y2, float z2, float u2, float v2,
                                 float x3, float y3, float z3, float u3, float v3,
                                 int color, int overlay, int light,
                                 int entityAndBlockEntity, short itemId) {
        // Exact left-to-right float sum starting from 0.0f matching MixinBufferBuilder.fillExtendedData(4).
        float midU = ((((0.0f + u0) + u1) + u2) + u3) / 4.0f;
        float midV = ((((0.0f + v0) + v1) + v2) + v3) / 4.0f;

        // Exact NormalHelper.computeFaceNormal arithmetic on quad vertices 0..3.
        float dx1 = x2 - x0;
        float dy1 = y2 - y0;
        float dz1 = z2 - z0;
        float dx2 = x3 - x1;
        float dy2 = y3 - y1;
        float dz2 = z3 - z1;
        float nx = dy1 * dz2 - dz1 * dy2;
        float ny = dz1 * dx2 - dx1 * dz2;
        float nz = dx1 * dy2 - dy1 * dx2;
        float len = (float) Math.sqrt((double) (nx * nx + ny * ny + nz * nz));
        if (len != 0.0f) {
            nx /= len;
            ny /= len;
            nz /= len;
        }

        int packedNormal = packNormI8(nx, ny, nz, 0.0f);
        int packedTangent = computeTangent(nx, ny, nz,
                x0, y0, z0, u0, v0,
                x1, y1, z1, u1, v1,
                x2, y2, z2, u2, v2);

        writeVertex(dest, x0, y0, z0, color, u0, v0, overlay, light,
                packedNormal, entityAndBlockEntity, itemId, midU, midV, packedTangent);
        writeVertex(dest + 56L, x1, y1, z1, color, u1, v1, overlay, light,
                packedNormal, entityAndBlockEntity, itemId, midU, midV, packedTangent);
        writeVertex(dest + 112L, x2, y2, z2, color, u2, v2, overlay, light,
                packedNormal, entityAndBlockEntity, itemId, midU, midV, packedTangent);
        writeVertex(dest + 168L, x3, y3, z3, color, u3, v3, overlay, light,
                packedNormal, entityAndBlockEntity, itemId, midU, midV, packedTangent);
        return dest + 224L;
    }

    public static long writePositionTexQuad(long dest,
                                            float x0, float y0, float z0, float u0, float v0,
                                            float x1, float y1, float z1, float u1, float v1,
                                            float x2, float y2, float z2, float u2, float v2,
                                            float x3, float y3, float z3, float u3, float v3) {
        writePositionTexVertex(dest, x0, y0, z0, u0, v0);
        writePositionTexVertex(dest + 20L, x1, y1, z1, u1, v1);
        writePositionTexVertex(dest + 40L, x2, y2, z2, u2, v2);
        writePositionTexVertex(dest + 60L, x3, y3, z3, u3, v3);
        return dest + 80L;
    }

    public static long writeCitadelCube(float[] geometry, float[] transformed, long dest,
                                        int color, int overlay, int light,
                                        int entityAndBlockEntity, short itemId) {
        for (int face = CITADEL_CORNER_FLOATS; face < CITADEL_TOTAL_FLOATS; face += CITADEL_FACE_FLOATS) {
            int indices = Float.floatToRawIntBits(geometry[face + 3]);
            int c0 = (indices & 15) * POSITION_COMPONENTS;
            int c1 = ((indices >>> 4) & 15) * POSITION_COMPONENTS;
            int c2 = ((indices >>> 8) & 15) * POSITION_COMPONENTS;
            int c3 = ((indices >>> 12) & 15) * POSITION_COMPONENTS;
            dest = writeQuad(dest,
                    transformed[c0], transformed[c0 + 1], transformed[c0 + 2], geometry[face + 4], geometry[face + 5],
                    transformed[c1], transformed[c1 + 1], transformed[c1 + 2], geometry[face + 6], geometry[face + 7],
                    transformed[c2], transformed[c2 + 1], transformed[c2 + 2], geometry[face + 8], geometry[face + 9],
                    transformed[c3], transformed[c3 + 1], transformed[c3 + 2], geometry[face + 10], geometry[face + 11],
                    color, overlay, light, entityAndBlockEntity, itemId);
        }
        return dest;
    }

    public static long writeCitadelPositionTexCube(float[] geometry, float[] transformed, long dest) {
        for (int face = CITADEL_CORNER_FLOATS; face < CITADEL_TOTAL_FLOATS; face += CITADEL_FACE_FLOATS) {
            int indices = Float.floatToRawIntBits(geometry[face + 3]);
            int c0 = (indices & 15) * POSITION_COMPONENTS;
            int c1 = ((indices >>> 4) & 15) * POSITION_COMPONENTS;
            int c2 = ((indices >>> 8) & 15) * POSITION_COMPONENTS;
            int c3 = ((indices >>> 12) & 15) * POSITION_COMPONENTS;
            dest = writePositionTexQuad(dest,
                    transformed[c0], transformed[c0 + 1], transformed[c0 + 2], geometry[face + 4], geometry[face + 5],
                    transformed[c1], transformed[c1 + 1], transformed[c1 + 2], geometry[face + 6], geometry[face + 7],
                    transformed[c2], transformed[c2 + 1], transformed[c2 + 2], geometry[face + 8], geometry[face + 9],
                    transformed[c3], transformed[c3 + 1], transformed[c3 + 2], geometry[face + 10], geometry[face + 11]);
        }
        return dest;
    }

    public static long writeTacZSharedCube(float[] geometry, float[] transformed, int cornerDataStart, long dest,
                                           int color, int overlay, int light,
                                           int entityAndBlockEntity, short itemId) {
        for (int face = 1; face < cornerDataStart; face += TACZ_SHARED_FACE_COMPONENTS) {
            int cornerIndices = (int) geometry[face + TACZ_NORMAL_COMPONENTS];
            int c0 = (cornerIndices & 15) * POSITION_COMPONENTS;
            int c1 = ((cornerIndices >>> 4) & 15) * POSITION_COMPONENTS;
            int c2 = ((cornerIndices >>> 8) & 15) * POSITION_COMPONENTS;
            int c3 = ((cornerIndices >>> 12) & 15) * POSITION_COMPONENTS;
            dest = writeQuad(dest,
                    transformed[c0], transformed[c0 + 1], transformed[c0 + 2], geometry[face + 4], geometry[face + 5],
                    transformed[c1], transformed[c1 + 1], transformed[c1 + 2], geometry[face + 6], geometry[face + 7],
                    transformed[c2], transformed[c2 + 1], transformed[c2 + 2], geometry[face + 8], geometry[face + 9],
                    transformed[c3], transformed[c3 + 1], transformed[c3 + 2], geometry[face + 10], geometry[face + 11],
                    color, overlay, light, entityAndBlockEntity, itemId);
        }
        return dest;
    }

    public static long writeTacZSharedPositionTexCube(float[] geometry, float[] transformed,
                                                      int cornerDataStart, long dest) {
        for (int face = 1; face < cornerDataStart; face += TACZ_SHARED_FACE_COMPONENTS) {
            int cornerIndices = (int) geometry[face + TACZ_NORMAL_COMPONENTS];
            int c0 = (cornerIndices & 15) * POSITION_COMPONENTS;
            int c1 = ((cornerIndices >>> 4) & 15) * POSITION_COMPONENTS;
            int c2 = ((cornerIndices >>> 8) & 15) * POSITION_COMPONENTS;
            int c3 = ((cornerIndices >>> 12) & 15) * POSITION_COMPONENTS;
            dest = writePositionTexQuad(dest,
                    transformed[c0], transformed[c0 + 1], transformed[c0 + 2], geometry[face + 4], geometry[face + 5],
                    transformed[c1], transformed[c1 + 1], transformed[c1 + 2], geometry[face + 6], geometry[face + 7],
                    transformed[c2], transformed[c2 + 1], transformed[c2 + 2], geometry[face + 8], geometry[face + 9],
                    transformed[c3], transformed[c3 + 1], transformed[c3 + 2], geometry[face + 10], geometry[face + 11]);
        }
        return dest;
    }

    public static long writeTacZExpandedCube(float[] geometry, Matrix4f positionMatrix, Vector4f pos, long dest,
                                             int color, int overlay, int light,
                                             int entityAndBlockEntity, short itemId) {
        for (int face = 0; face < geometry.length; face += TACZ_EXPANDED_FACE_COMPONENTS) {
            int v0 = face + TACZ_NORMAL_COMPONENTS;
            pos.set(geometry[v0], geometry[v0 + 1], geometry[v0 + 2], 1.0f).mul(positionMatrix);
            float x0 = pos.x();
            float y0 = pos.y();
            float z0 = pos.z();
            float u0 = geometry[v0 + 3];
            float v0Tex = geometry[v0 + 4];

            int v1 = v0 + 5;
            pos.set(geometry[v1], geometry[v1 + 1], geometry[v1 + 2], 1.0f).mul(positionMatrix);
            float x1 = pos.x();
            float y1 = pos.y();
            float z1 = pos.z();
            float u1 = geometry[v1 + 3];
            float v1Tex = geometry[v1 + 4];

            int v2 = v1 + 5;
            pos.set(geometry[v2], geometry[v2 + 1], geometry[v2 + 2], 1.0f).mul(positionMatrix);
            float x2 = pos.x();
            float y2 = pos.y();
            float z2 = pos.z();
            float u2 = geometry[v2 + 3];
            float v2Tex = geometry[v2 + 4];

            int v3 = v2 + 5;
            pos.set(geometry[v3], geometry[v3 + 1], geometry[v3 + 2], 1.0f).mul(positionMatrix);
            float x3 = pos.x();
            float y3 = pos.y();
            float z3 = pos.z();
            float u3 = geometry[v3 + 3];
            float v3Tex = geometry[v3 + 4];

            dest = writeQuad(dest,
                    x0, y0, z0, u0, v0Tex,
                    x1, y1, z1, u1, v1Tex,
                    x2, y2, z2, u2, v2Tex,
                    x3, y3, z3, u3, v3Tex,
                    color, overlay, light, entityAndBlockEntity, itemId);
        }
        return dest;
    }

    private static void writeVertex(long dst, float x, float y, float z, int color,
                                    float u, float v, int overlay, int light, int packedNormal,
                                    int entityAndBlockEntity, short itemId,
                                    float midU, float midV, int packedTangent) {
        MemoryUtil.memPutFloat(dst, x);
        MemoryUtil.memPutFloat(dst + 4L, y);
        MemoryUtil.memPutFloat(dst + 8L, z);
        MemoryUtil.memPutInt(dst + 12L, color);
        MemoryUtil.memPutFloat(dst + 16L, u);
        MemoryUtil.memPutFloat(dst + 20L, v);
        MemoryUtil.memPutInt(dst + 24L, overlay);
        MemoryUtil.memPutInt(dst + 28L, light);
        MemoryUtil.memPutInt(dst + 32L, packedNormal);
        MemoryUtil.memPutInt(dst + 36L, entityAndBlockEntity);
        MemoryUtil.memPutShort(dst + 40L, itemId);
        MemoryUtil.memPutFloat(dst + 42L, midU);
        MemoryUtil.memPutFloat(dst + 46L, midV);
        MemoryUtil.memPutInt(dst + 50L, packedTangent);
    }

    private static void writePositionTexVertex(long dst, float x, float y, float z, float u, float v) {
        MemoryUtil.memPutFloat(dst, x);
        MemoryUtil.memPutFloat(dst + 4L, y);
        MemoryUtil.memPutFloat(dst + 8L, z);
        MemoryUtil.memPutFloat(dst + 12L, u);
        MemoryUtil.memPutFloat(dst + 16L, v);
    }

    /** Exact replica of {@code net.irisshaders.iris.vertices.NormI8.pack(float, float, float, float)}. */
    static int packNormI8(float x, float y, float z, float w) {
        return (((int) (x * 127.0f)) & 0xFF)
                | ((((int) (y * 127.0f)) & 0xFF) << 8)
                | ((((int) (z * 127.0f)) & 0xFF) << 16)
                | ((((int) (w * 127.0f)) & 0xFF) << 24);
    }

    /** Exact replica of {@code net.irisshaders.iris.vertices.NormalHelper.computeTangent(18 floats)}. */
    static int computeTangent(float normalX, float normalY, float normalZ,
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
}
