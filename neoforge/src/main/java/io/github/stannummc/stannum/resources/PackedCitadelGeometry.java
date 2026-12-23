package io.github.stannummc.stannum.resources;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.stannummc.stannum.compat.EntityBatch;
import it.unimi.dsi.fastutil.objects.ObjectList;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** The three model libraries still use the same six faces and eight corners in 1.21.1. */
public final class PackedCitadelGeometry {
    public static final boolean NATIVE_ARENA_ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.citadelNativeArena", "true"));
    private static final int CORNERS = 8;
    private static final int POSITION_COMPONENTS = 3;
    private static final int CORNER_FLOATS = CORNERS * POSITION_COMPONENTS;
    private static final int FACES = 6;
    private static final int FACE_FLOATS = 12;
    public static final int TOTAL_FLOATS = CORNER_FLOATS + FACES * FACE_FLOATS;

    public interface Holder {
        float[] stannum$packedGeometry();
    }

    private final Vector4f[] corners = new Vector4f[CORNERS];
    private final Vector3f normal = new Vector3f();
    private EntityBatch batch;

    public PackedCitadelGeometry() {
        for (int i = 0; i < corners.length; i++) corners[i] = new Vector4f();
    }

    public boolean draw(ObjectList<?> boxes, PoseStack.Pose pose, VertexConsumer out,
                        int light, int overlay, int color, boolean normalize) {
        int count = boxes.size();
        if (count == 0) return true;
        for (int i = 0; i < count; i++) {
            if (!(boxes.get(i) instanceof Holder holder) || holder.stannum$packedGeometry() == null) return false;
        }
        // Citadel normalizes the transformed normal even after non-uniform scaling.
        EntityBatch target = normalize || !NATIVE_ARENA_ENABLED ? null : EntityBatch.begin(batch, out, count);
        if (target != null) {
            batch = target;
            for (int i = 0; i < count; i++) append(target, ((Holder) boxes.get(i)).stannum$packedGeometry());
            if (target.draw(pose, out, light, overlay, color)) return true;
        }
        for (int i = 0; i < count; i++) {
            float[] data = ((Holder) boxes.get(i)).stannum$packedGeometry();
            for (int j = 0; j < CORNERS; j++) {
                int p = j * 3;
                corners[j].set(data[p], data[p + 1], data[p + 2], 1.0f).mul(pose.pose());
            }
            for (int face = CORNER_FLOATS; face < TOTAL_FLOATS; face += FACE_FLOATS) {
                normal.set(data[face], data[face + 1], data[face + 2]).mul(pose.normal());
                if (normalize) normal.normalize();
                int indices = Float.floatToRawIntBits(data[face + 3]);
                for (int uv = face + 4; uv < face + FACE_FLOATS; uv += 2, indices >>>= 4) {
                    Vector4f p = corners[indices & 15];
                    out.addVertex(p.x, p.y, p.z, color, data[uv], data[uv + 1],
                            overlay, light, normal.x, normal.y, normal.z);
                }
            }
        }
        return true;
    }

    private void append(EntityBatch target, float[] data) {
        for (int face = CORNER_FLOATS; face < TOTAL_FLOATS; face += FACE_FLOATS) {
            target.normal(normal.set(data[face], data[face + 1], data[face + 2]));
            int indices = Float.floatToRawIntBits(data[face + 3]);
            for (int uv = face + 4; uv < face + FACE_FLOATS; uv += 2, indices >>>= 4) {
                int p = (indices & 15) * 3;
                target.vertex(normal.set(data[p], data[p + 1], data[p + 2]), 1, data[uv], data[uv + 1]);
            }
        }
    }

    public static float[] pack(int texOffX, int texOffY,
                               float x, float y, float z,
                               float width, float height, float depth,
                               float deltaX, float deltaY, float deltaZ,
                               boolean mirror, float texWidth, float texHeight) {
        float x2 = x + width;
        float y2 = y + height;
        float z2 = z + depth;
        x -= deltaX;
        y -= deltaY;
        z -= deltaZ;
        x2 += deltaX;
        y2 += deltaY;
        z2 += deltaZ;
        if (mirror) {
            float swap = x2;
            x2 = x;
            x = swap;
        }

        float[] geometry = new float[TOTAL_FLOATS];
        float x1s = x / 16.0F;
        float y1s = y / 16.0F;
        float z1s = z / 16.0F;
        float x2s = x2 / 16.0F;
        float y2s = y2 / 16.0F;
        float z2s = z2 / 16.0F;

        setCorner(geometry, 0, x1s, y1s, z1s);
        setCorner(geometry, 1, x2s, y1s, z1s);
        setCorner(geometry, 2, x2s, y2s, z1s);
        setCorner(geometry, 3, x1s, y2s, z1s);
        setCorner(geometry, 4, x1s, y1s, z2s);
        setCorner(geometry, 5, x2s, y1s, z2s);
        setCorner(geometry, 6, x2s, y2s, z2s);
        setCorner(geometry, 7, x1s, y2s, z2s);

        float f4 = (float) texOffX;
        float f5 = (float) texOffX + depth;
        float f6 = (float) texOffX + depth + width;
        float f7 = (float) texOffX + depth + width + width;
        float f8 = (float) texOffX + depth + width + depth;
        float f9 = (float) texOffX + depth + width + depth + width;
        float f10 = (float) texOffY;
        float f11 = (float) texOffY + depth;
        float f12 = (float) texOffY + depth + height;

        // Matches exact quads[0..5] layout in TabulaModelRenderUtils$ModelBox.<init>
        packFace(geometry, 0, 5, 1, 2, 6, f6, f11, f8, f12, texWidth, texHeight, mirror, 1.0F, 0.0F, 0.0F, mirror ? 2 : 1);
        packFace(geometry, 1, 0, 4, 7, 3, f4, f11, f5, f12, texWidth, texHeight, mirror, -1.0F, 0.0F, 0.0F, mirror ? 1 : 2);
        packFace(geometry, 2, 5, 4, 0, 1, f5, f10, f6, f11, texWidth, texHeight, mirror, 0.0F, -1.0F, 0.0F, 4);
        packFace(geometry, 3, 2, 3, 7, 6, f6, f11, f7, f10, texWidth, texHeight, mirror, 0.0F, 1.0F, 0.0F, 3);
        packFace(geometry, 4, 1, 0, 3, 2, f5, f11, f6, f12, texWidth, texHeight, mirror, 0.0F, 0.0F, -1.0F, 6);
        packFace(geometry, 5, 4, 5, 6, 7, f8, f11, f9, f12, texWidth, texHeight, mirror, 0.0F, 0.0F, 1.0F, 5);
        return geometry;
    }

    private static void setCorner(float[] geometry, int corner, float x, float y, float z) {
        int offset = corner * POSITION_COMPONENTS;
        geometry[offset] = x;
        geometry[offset + 1] = y;
        geometry[offset + 2] = z;
    }

    private static void packFace(float[] geometry, int faceIndex,
                                 int c0, int c1, int c2, int c3,
                                 float u1, float v1, float u2, float v2,
                                 float texWidth, float texHeight, boolean mirror,
                                 float nx, float ny, float nz, int normalAxis) {
        int base = CORNER_FLOATS + faceIndex * FACE_FLOATS;
        geometry[base] = mirror ? nx * -1.0F : nx;
        geometry[base + 1] = mirror ? ny * 1.0F : ny;
        geometry[base + 2] = mirror ? nz * 1.0F : nz;

        float du = 0.0F / texWidth;
        float dv = 0.0F / texHeight;
        float uRight = u2 / texWidth - du;
        float uLeft = u1 / texWidth + du;
        float vTop = v1 / texHeight + dv;
        float vBot = v2 / texHeight - dv;

        int indices;
        if (mirror) {
            indices = c3 | (c2 << 4) | (c1 << 8) | (c0 << 12) | (normalAxis << 16);
            geometry[base + 4] = uRight;
            geometry[base + 5] = vBot;
            geometry[base + 6] = uLeft;
            geometry[base + 7] = vBot;
            geometry[base + 8] = uLeft;
            geometry[base + 9] = vTop;
            geometry[base + 10] = uRight;
            geometry[base + 11] = vTop;
        } else {
            indices = c0 | (c1 << 4) | (c2 << 8) | (c3 << 12) | (normalAxis << 16);
            geometry[base + 4] = uRight;
            geometry[base + 5] = vTop;
            geometry[base + 6] = uLeft;
            geometry[base + 7] = vTop;
            geometry[base + 8] = uLeft;
            geometry[base + 9] = vBot;
            geometry[base + 10] = uRight;
            geometry[base + 11] = vBot;
        }
        geometry[base + 3] = Float.intBitsToFloat(indices);
    }

}
