package io.github.stannummc.stannum.compat;

import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.joml.Vector4f;

/** Used only for local scratch vectors whose scalar components are read before the next call. */
public final class RenderVectors {
    private static final ThreadLocal<Vector3f> NORMAL = ThreadLocal.withInitial(Vector3f::new);
    private static final ThreadLocal<Vector4f> VERTEX = ThreadLocal.withInitial(Vector4f::new);

    private RenderVectors() {}

    public static Vector3f normal(Vector3fc value) {
        return NORMAL.get().set(value);
    }

    public static Vector4f position(float x, float y, float z, float w) {
        return VERTEX.get().set(x, y, z, w);
    }
}
