package io.github.stannummc.stannum.compat.embeddium;

import it.unimi.dsi.fastutil.floats.FloatArrayList;

/** The analyzer owns the list for one mesh. Its spare capacity must never reach the plane test or SortState. */
public final class QuadCenterView {
    private QuadCenterView() {}

    public static float[] read(FloatArrayList centers) {
        if (centers.getClass() == FloatArrayList.class) {
            int count = centers.size();
            if (count > 0 && count % 3 == 0 && count <= centers.elements().length) return centers.elements();
        }
        return centers.toArray(new float[0]);
    }

    public static int length(float[] view, FloatArrayList centers) {
        return borrowed(view, centers) ? centers.size() : view.length;
    }

    public static float[] snapshot(float[] view, FloatArrayList centers) {
        return borrowed(view, centers) ? centers.toFloatArray() : view;
    }

    private static boolean borrowed(float[] view, FloatArrayList centers) {
        return centers.getClass() == FloatArrayList.class && centers.elements() == view;
    }
}
