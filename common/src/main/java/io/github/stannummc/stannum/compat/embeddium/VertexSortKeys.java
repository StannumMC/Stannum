package io.github.stannummc.stannum.compat.embeddium;

/** One detached exact-length buffer per thread. A failed sort never returns its array. */
public final class VertexSortKeys {
    private static final int LIMIT = 1024;
    private static final ThreadLocal<float[]> LAST = new ThreadLocal<>();

    private VertexSortKeys() {}

    public static float[] take(int size) {
        if (size > 0 && size <= LIMIT) {
            float[] last = LAST.get();
            if (last != null && last.length == size) {
                LAST.set(null);
                return last;
            }
        }
        return new float[size];
    }

    public static void release(float[] keys) {
        if (keys.length > 0 && keys.length <= LIMIT) LAST.set(keys);
    }
}
