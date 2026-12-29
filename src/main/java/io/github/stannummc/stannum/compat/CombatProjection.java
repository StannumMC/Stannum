package io.github.stannummc.stannum.compat;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Better Combat's SAT, specialized only for the second box being axis aligned. */
public final class CombatProjection {
    private CombatProjection() {}

    public static boolean vanilla(Vec3 v) {
        return v != null && v.getClass() == Vec3.class;
    }

    private static boolean bounded(Vec3 v, double limit) {
        return vanilla(v) && Math.abs(v.f_82479_) <= limit
                && Math.abs(v.f_82480_) <= limit && Math.abs(v.f_82481_) <= limit;
    }

    /** A negative result requests the original OBB constructor and dispatch, before any virtual vector operations. */
    public static int intersects(Vec3[] vertices, Vec3 x, Vec3 y, Vec3 z, AABB target) {
        if (target == null || target.getClass() != AABB.class || vertices == null || vertices.length != 8
                || !bounded(x, 16) || !bounded(y, 16) || !bounded(z, 16)) return -1;
        for (var v : vertices) if (!bounded(v, 30_000_000)) return -1;
        double x0 = target.f_82288_, y0 = target.f_82289_, z0 = target.f_82290_;
        double x1 = target.f_82291_, y1 = target.f_82292_, z1 = target.f_82293_;
        if (!(Math.abs(x0) <= 30_000_000 && Math.abs(y0) <= 30_000_000 && Math.abs(z0) <= 30_000_000
                && Math.abs(x1) <= 30_000_000 && Math.abs(y1) <= 30_000_000 && Math.abs(z1) <= 30_000_000)) return -1;
        double dx = Math.abs(x1 - x0) / 2, dy = Math.abs(y1 - y0) / 2, dz = Math.abs(z1 - z0) / 2;
        if (dx > 16 || dy > 16 || dz > 16) return -1;
        double cx = (x1 + x0) / 2, cy = (y1 + y0) / 2, cz = (z1 + z0) / 2;
        // Preserve center ± radius rounding. Testing the incoming endpoints directly changes edge contacts.
        Bounds b = new Bounds(cx - dx, cy - dy, cz - dz, cx + dx, cy + dy, cz + dz);
        if (b.separated(vertices, x) || b.separated(vertices, y) || b.separated(vertices, z)) return 0;
        Vec3 u = new Vec3(dx, 0, 0), v = new Vec3(0, dy, 0), w = new Vec3(0, 0, dz);
        if (b.separated(vertices, u) || b.separated(vertices, v) || b.separated(vertices, w)) return 0;
        return b.separatedCross(vertices, x, u, v, w) || b.separatedCross(vertices, y, u, v, w)
                || b.separatedCross(vertices, z, u, v, w) ? 0 : 1;
    }

    private record Bounds(double x0, double y0, double z0, double x1, double y1, double z1) {
        private boolean separatedCross(Vec3[] vertices, Vec3 axis, Vec3 u, Vec3 v, Vec3 w) {
            return separated(vertices, cross(axis, u)) || separated(vertices, cross(axis, v))
                    || separated(vertices, cross(axis, w));
        }

        private boolean separated(Vec3[] vertices, Vec3 axis) {
            if (axis.equals(Vec3.f_82478_)) return false;
            double x = axis.f_82479_, y = axis.f_82480_, z = axis.f_82481_;
            double lo = Double.POSITIVE_INFINITY, hi = Double.NEGATIVE_INFINITY;
            for (Vec3 point : vertices) {
                double d = point.f_82479_ * x + point.f_82480_ * y + point.f_82481_ * z;
                if (d < lo) lo = d;
                if (d > hi) hi = d;
            }
            double min = (x >= 0 ? x0 : x1) * x + (y >= 0 ? y0 : y1) * y + (z >= 0 ? z0 : z1) * z;
            double max = (x >= 0 ? x1 : x0) * x + (y >= 0 ? y1 : y0) * y + (z >= 0 ? z1 : z0) * z;
            return Math.max(hi, max) - Math.min(lo, min) >= hi - lo + max - min;
        }
    }

    // The full cross product matters: Vec3.equals(ZERO) distinguishes negative zero.
    private static Vec3 cross(Vec3 a, Vec3 b) {
        return new Vec3(a.f_82480_ * b.f_82481_ - a.f_82481_ * b.f_82480_,
                a.f_82481_ * b.f_82479_ - a.f_82479_ * b.f_82481_,
                a.f_82479_ * b.f_82480_ - a.f_82480_ * b.f_82479_);
    }
}
