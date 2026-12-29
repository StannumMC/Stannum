package io.github.stannummc.stannum.compat;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.world.phys.AABB;

public final class CloudSampleBounds {
    private CloudSampleBounds() {}

    public static void add(ObjectArrayList<AABB> points, AABB point) {
        if (points.isEmpty()) points.ensureCapacity(100);
        points.add(point);
    }

    /** Only the completed private sample list is read. No resampling or extra random draws on fallback. */
    public static AABB bounds(ObjectArrayList<AABB> points) {
        if (points.isEmpty()) return null;
        AABB first = points.get(0);
        if (points.size() == 1) return first;
        if (!finite(first)) return fold(points);
        double x0 = first.minX, y0 = first.minY, z0 = first.minZ;
        double x1 = first.maxX, y1 = first.maxY, z1 = first.maxZ;
        for (int i = 1; i < points.size(); i++) {
            AABB p = points.get(i);
            if (!finite(p)) return fold(points);
            x0 = Math.min(x0, p.minX);
            y0 = Math.min(y0, p.minY);
            z0 = Math.min(z0, p.minZ);
            x1 = Math.max(x1, p.maxX);
            y1 = Math.max(y1, p.maxY);
            z1 = Math.max(z1, p.maxZ);
        }
        return new AABB(x0, y0, z0, x1, y1, z1);
    }

    private static boolean finite(AABB point) {
        // The verified generator always constructs a point with identical min/max coordinates.
        return Double.isFinite(point.minX) && Double.isFinite(point.minY) && Double.isFinite(point.minZ);
    }

    private static AABB fold(ObjectArrayList<AABB> points) {
        AABB bounds = points.get(0);
        for (int i = 1; i < points.size(); i++) bounds = bounds.minmax(points.get(i));
        return bounds;
    }
}
