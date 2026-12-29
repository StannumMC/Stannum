package io.github.stannummc.stannum.compat;

import net.minecraft.world.phys.Vec3;

/** One of Epic Fight's own axes. Do not replace the projected lengths with an absolute dot comparison. */
public final class EpicFightProjection {
    private EpicFightProjection() {}

    public static int overlap(Vec3 axis, Vec3 offset, Vec3[] a, Vec3[] b) {
        if (!CombatProjection.vanilla(axis) || !CombatProjection.vanilla(offset)) return -1;
        double x = maximum(axis, a);
        if (x < 0) return -1;
        double y = maximum(axis, b);
        if (y < 0) return -1;
        double inverse = 1.0 / (axis.f_82479_ * axis.f_82479_ + axis.f_82480_ * axis.f_82480_
                + axis.f_82481_ * axis.f_82481_);
        return length(axis, axis.m_82526_(offset), inverse)
                < length(axis, x, inverse) + length(axis, y, inverse) ? 1 : 0;
    }

    private static double maximum(Vec3 axis, Vec3[] points) {
        if (points == null) return -1;
        double best = -1;
        for (var point : points) {
            if (!CombatProjection.vanilla(point)) return -1;
            double d = axis.m_82526_(point);
            if (!(d > 0)) {
                d = axis.f_82479_ * (point.f_82479_ * -1.0) + axis.f_82480_ * (point.f_82480_ * -1.0)
                        + axis.f_82481_ * (point.f_82481_ * -1.0);
            }
            if (d > best) best = d;
        }
        return best;
    }

    private static double length(Vec3 axis, double dot, double inverse) {
        double x = dot * axis.f_82479_ * inverse;
        double y = dot * axis.f_82480_ * inverse;
        double z = dot * axis.f_82481_ * inverse;
        return Math.sqrt(x * x + y * y + z * z);
    }
}
