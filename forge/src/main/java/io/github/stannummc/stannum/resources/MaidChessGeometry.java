package io.github.stannummc.stannum.resources;

import com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockPart;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.floats.FloatArrayList;

/** Resolved object-space quads for the immutable chess piece owned by one model instance. */
public final class MaidChessGeometry {
    private static final float[] UNSUPPORTED = new float[0];

    private MaidChessGeometry() {}

    public static float[] capture(BedrockPart part) {
        Recorder recorder = new Recorder();
        try {
            part.render(new PoseStack(), recorder, 0, 0, 1, 1, 1, 1);
        } catch (UnsupportedGeometry ignored) {
            return UNSUPPORTED;
        }
        return (recorder.vertices & 3) == 0 ? recorder.data.toFloatArray() : UNSUPPORTED;
    }

    private static final class Recorder implements VertexConsumer {
        final FloatArrayList data = new FloatArrayList();
        int vertices;
        float normalX, normalY, normalZ;

        @Override
        public void m_5954_(float x, float y, float z, float r, float g, float b, float a,
                            float u, float v, int overlay, int light, float nx, float ny, float nz) {
            if (r != 1 || g != 1 || b != 1 || a != 1 || overlay != 0 || light != 0) throw new UnsupportedGeometry();
            if ((vertices++ & 3) == 0) {
                normalX = nx;
                normalY = ny;
                normalZ = nz;
                data.add(nx);
                data.add(ny);
                data.add(nz);
            } else if (nx != normalX || ny != normalY || nz != normalZ) {
                throw new UnsupportedGeometry();
            }
            data.add(x);
            data.add(y);
            data.add(z);
            data.add(u);
            data.add(v);
        }

        @Override public VertexConsumer m_5483_(double x, double y, double z) { throw new UnsupportedGeometry(); }
        @Override public VertexConsumer m_6122_(int r, int g, int b, int a) { throw new UnsupportedGeometry(); }
        @Override public VertexConsumer m_7421_(float u, float v) { throw new UnsupportedGeometry(); }
        @Override public VertexConsumer m_7122_(int u, int v) { throw new UnsupportedGeometry(); }
        @Override public VertexConsumer m_7120_(int u, int v) { throw new UnsupportedGeometry(); }
        @Override public VertexConsumer m_5601_(float x, float y, float z) { throw new UnsupportedGeometry(); }
        @Override public void m_5752_() { throw new UnsupportedGeometry(); }
        @Override public void m_7404_(int r, int g, int b, int a) { throw new UnsupportedGeometry(); }
        @Override public void m_141991_() { throw new UnsupportedGeometry(); }
    }

    private static final class UnsupportedGeometry extends RuntimeException {}
}
