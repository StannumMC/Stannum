package io.github.stannummc.stannum.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector4f;

public interface SkinVertexSink {
    boolean stannum$compactSkinFormat();

    static boolean ready(VertexConsumer sink, float[] polygons, int count, Vector4f[] vertices, Matrix4f pose, Matrix3f normal) {
        if (!(sink instanceof SkinVertexSink buffer) || sink.getClass() != BufferBuilder.class || !RenderSystem.isOnRenderThread()
                || !buffer.stannum$compactSkinFormat() || polygons == null || polygons.length % 23 != 0
                || count <= 0 || count != polygons.length / 23 || vertices == null || vertices.length != 4
                || pose == null || pose.getClass() != Matrix4f.class || normal == null || normal.getClass() != Matrix3f.class) {
            return false;
        }
        for (var vertex : vertices) if (vertex == null || vertex.getClass() != Vector4f.class) return false;
        return true;
    }
}
