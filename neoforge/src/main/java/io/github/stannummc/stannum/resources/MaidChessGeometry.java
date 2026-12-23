package io.github.stannummc.stannum.resources;

import com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockPart;
import com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockCube;
import com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockCubeBox;
import com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockCubePerFace;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import org.joml.Vector3f;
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

    public static float[] captureCubes(List<BedrockCube> cubes) {
        Recorder recorder = new Recorder();
        var pose = new PoseStack().last();
        Vector3f[] normals = {new Vector3f(0, -1, 0), new Vector3f(0, 1, 0),
                new Vector3f(0, 0, -1), new Vector3f(0, 0, 1), new Vector3f(-1, 0, 0), new Vector3f(1, 0, 0)};
        try {
            for (BedrockCube cube : cubes) {
                if (cube.getClass() != BedrockCubeBox.class && cube.getClass() != BedrockCubePerFace.class) {
                    return UNSUPPORTED;
                }
                cube.compile(pose, normals, recorder, 0, 0, 1, 1, 1, 1);
            }
            return (recorder.vertices & 3) == 0 ? recorder.data.toFloatArray() : UNSUPPORTED;
        } catch (UnsupportedGeometry ignored) {
            return UNSUPPORTED;
        }
    }

    public static void render(float[] geometry, PoseStack.Pose pose, VertexConsumer consumer,
                              int light, int overlay, float red, float green, float blue, float alpha) {
        Vector3f p = new Vector3f();
        Vector3f n = new Vector3f();
        for (int i = 0; i < geometry.length;) {
            n.set(geometry[i++], geometry[i++], geometry[i++]).mul(pose.normal());
            for (int j = 0; j < 4; j++) {
                p.set(geometry[i++], geometry[i++], geometry[i++]).mulPosition(pose.pose());
                consumer.addVertex(p.x, p.y, p.z).setColor(red, green, blue, alpha)
                        .setUv(geometry[i++], geometry[i++]).setOverlay(overlay).setLight(light).setNormal(n.x, n.y, n.z);
            }
        }
    }

    private static final class Recorder implements VertexConsumer {
        final FloatArrayList data = new FloatArrayList();
        int vertices;
        float x, y, z, u, v;
        float normalX, normalY, normalZ;

        @Override public VertexConsumer addVertex(float x, float y, float z) {
            this.x = x;
            this.y = y;
            this.z = z;
            return this;
        }

        @Override public VertexConsumer setColor(int r, int g, int b, int a) {
            if (r != 255 || g != 255 || b != 255 || a != 255) throw new UnsupportedGeometry();
            return this;
        }

        @Override public VertexConsumer setUv(float u, float v) {
            this.u = u;
            this.v = v;
            return this;
        }

        @Override public VertexConsumer setUv1(int u, int v) {
            if (u != 0 || v != 0) throw new UnsupportedGeometry();
            return this;
        }

        @Override public VertexConsumer setUv2(int u, int v) {
            if (u != 0 || v != 0) throw new UnsupportedGeometry();
            return this;
        }

        @Override public VertexConsumer setNormal(float nx, float ny, float nz) {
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
            return this;
        }
    }

    private static final class UnsupportedGeometry extends RuntimeException {}
}
