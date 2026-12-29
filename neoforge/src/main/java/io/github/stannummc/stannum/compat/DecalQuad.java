package io.github.stannummc.stannum.compat;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;

public final class DecalQuad {
    private DecalQuad() {}

    @FunctionalInterface
    public interface Vertex {
        void draw(VertexConsumer out, Camera camera, float alpha, float x, float y, float z, float u, float v,
                  float red, float green, float blue, int light);
    }

    public static boolean draw(VertexConsumer out, Camera camera, float centerX, float centerZ,
                               float x0, float x1, float y, float z0, float z1,
                               float u0, float u1, float v0, float v1, float scale, float alpha,
                               float rotation, float red, float green, float blue, int light, Vertex vertex) {
        if (!(scale > 0) || !Float.isFinite(scale) || !Float.isFinite(rotation)
                || !Float.isFinite(x0) || !Float.isFinite(x1) || !Float.isFinite(z0) || !Float.isFinite(z1)) return false;
        float cos = (float) Math.cos(-rotation);
        float sin = (float) Math.sin(-rotation);
        for (int i = 0; i < 4; i++) {
            float x = i == 0 || i == 3 ? x0 : x1;
            float z = i < 2 ? z0 : z1;
            float dx = x + -centerX;
            float dz = z + -centerZ;
            float rx = dx * cos - dz * sin;
            float rz = dx * sin + dz * cos;
            float u = (rx / (2.0F * scale) + 0.5F) * (u1 - u0) + u0;
            float v = (rz / (2.0F * scale) + 0.5F) * (v1 - v0) + v0;
            vertex.draw(out, camera, alpha, x, y, z, u, v, red, green, blue, light);
        }
        return true;
    }
}
