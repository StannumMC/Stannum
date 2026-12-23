package io.github.stannummc.stannum.compat;

import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.stannummc.stannum.mixin.meteorshower.MeteorFrustumAccess;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.List;

/** Two adjacent sections suffice to emit the complete trail. Scratch belongs to one provider. */
public final class MeteorShowerTrailCompat {
    // Only set during the render thread's OctoLib pass. Nested passes restore the outer view.
    private static RenderLevelStageEvent view;
    private final java.util.ArrayList<Vec3> sampled = new java.util.ArrayList<>(56);

    public static RenderLevelStageEvent setView(RenderLevelStageEvent event) {
        var previous = view;
        view = event;
        return previous;
    }

    public static int pointLimit(double distanceSq) {
        if (distanceSq > 520.0 * 520.0) return 8;
        if (distanceSq > 260.0 * 260.0) return 12;
        if (distanceSq > 90.0 * 90.0) return 24;
        if (distanceSq > 55.0 * 55.0) return 38;
        return 56;
    }

    public boolean visible(List<Vec3> points, Vec3 origin, double scale) {
        if (view == null || view.getFrustum() == null || !Double.isFinite(scale)) return true;
        Vec3 first = points.getFirst();
        double x0 = first.x, y0 = first.y, z0 = first.z;
        double x1 = x0, y1 = y0, z1 = z0;
        for (int i = 1; i < points.size(); i++) {
            Vec3 p = points.get(i);
            x0 = Math.min(x0, p.x);
            y0 = Math.min(y0, p.y);
            z0 = Math.min(z0, p.z);
            x1 = Math.max(x1, p.x);
            y1 = Math.max(y1, p.y);
            z1 = Math.max(z1, p.z);
        }
        double margin = Math.max(2.0, scale * 2.5);
        return isBoxVisible(view.getFrustum(), origin.x + x0 - margin, origin.y + y0 - margin, origin.z + z0 - margin,
                origin.x + x1 + margin, origin.y + y1 + margin, origin.z + z1 + margin);
    }

    public static boolean isBoxVisible(Frustum frustum,
                                       double minX, double minY, double minZ,
                                       double maxX, double maxY, double maxZ) {
        if (frustum == null) {
            return true;
        }
        if (frustum.getClass() == Frustum.class && frustum instanceof MeteorFrustumAccess access) {
            return access.stannum$trailVisible(minX, minY, minZ, maxX, maxY, maxZ);
        }
        return frustum.isVisible(new AABB(minX, minY, minZ, maxX, maxY, maxZ));
    }

    private final double[] sin;
    private final double[] cos;
    private final double[] first;
    private final double[] second;

    public MeteorShowerTrailCompat(int sides) {
        first = new double[3 * sides];
        second = new double[3 * sides];
        cos = new double[sides];
        sin = new double[sides];
        for (int i = 0; i < sides; i++) {
            double radians = Math.toRadians((360.0 / sides) * i);
            cos[i] = Math.cos(radians);
            sin[i] = Math.sin(radians);
        }
    }

    public int sides() {
        return sin.length;
    }

    public void draw(List<Vec3> points, Vec3 origin, double scale, double power, int startColor, int endColor,
                     Matrix4f matrix, VertexConsumer consumer) {
        int max = view == null ? points.size() : pointLimit(view.getCamera().getPosition().distanceToSqr(origin));
        if (points.size() <= max) {
            emit(points, scale, power, startColor, endColor, matrix, consumer);
            return;
        }
        try {
            // Keep both ends of the trail. Never trim the live buffer used to update it next tick.
            for (int i = 0; i < max; i++) {
                int index = (int) ((long) i * (points.size() - 1) / (max - 1));
                sampled.add(points.get(index));
            }
            emit(sampled, scale, power, startColor, endColor, matrix, consumer);
        } finally {
            sampled.clear();
        }
    }

    private void emit(List<Vec3> points, double scale, double power, int startColor, int endColor,
                     Matrix4f matrix, VertexConsumer consumer) {
        int last = points.size() - 1;
        double[] left = first;
        double[] right = second;
        build(points, 0, last, scale, power, left);
        int color = startColor;
        for (int i = 1; i <= last; i++) {
            build(points, i, last, scale, power, right);
            int nextColor = lerpArgb(startColor, endColor, (float) i / last);
            if (points.get(i).distanceToSqr(points.get(i - 1)) >= 1.0E-6) {
                for (int j = 0; j < left.length; j += 3) {
                    int next = j + 3 == left.length ? 0 : j + 3;
                    vertex(consumer, matrix, left, j, color);
                    vertex(consumer, matrix, left, next, color);
                    vertex(consumer, matrix, right, next, nextColor);
                    vertex(consumer, matrix, right, j, nextColor);
                }
            }
            double[] swap = left;
            left = right;
            right = swap;
            color = nextColor;
        }
    }

    private static void vertex(VertexConsumer consumer, Matrix4f matrix, double[] positions, int i, int color) {
        consumer.addVertex(matrix, (float) positions[i], (float) positions[i + 1], (float) positions[i + 2])
                .setColor(color);
    }

    private void build(List<Vec3> points, int i, int last, double scale, double power, double[] output) {
        Vec3 point = points.get(i);
        Vec3 before = points.get(Math.max(0, i - 1));
        Vec3 after = points.get(Math.min(last, i + 1));
        double x = after.x - before.x;
        double y = after.y - before.y;
        double z = after.z - before.z;
        double length = x * x + y * y + z * z;
        double px = -z;
        double py = 0;
        double pz = x;
        double perpendicular = px * px + pz * pz;
        if (perpendicular < 1.0E-6) {
            px = 0;
            py = z;
            pz = -y;
            perpendicular = py * py + pz * pz;
        }
        double radius = scale * Math.pow(1.0 - (double) i / last, power);
        if (length < 1.0E-6 || perpendicular < 1.0E-6 || radius <= 1.0E-6) {
            for (int j = 0; j < output.length; j += 3) {
                output[j] = point.x;
                output[j + 1] = point.y;
                output[j + 2] = point.z;
            }
            return;
        }
        double axisLength = Math.sqrt(length);
        double normalLength = Math.sqrt(perpendicular);
        double a = x / axisLength;
        double b = y / axisLength;
        double c = z / axisLength;
        double vx = px / normalLength * radius;
        double vy = py / normalLength * radius;
        double vz = pz / normalLength * radius;
        for (int j = 0; j < sin.length; j++) {
            double s = sin[j];
            double t = cos[j];
            double k = 1.0 - t;
            output[j * 3] = point.x + (vx * (a * a * k + t) + vy * (a * b * k - c * s) + vz * (a * c * k + b * s));
            output[j * 3 + 1] = point.y + (vx * (b * a * k + c * s) + vy * (b * b * k + t) + vz * (b * c * k - a * s));
            output[j * 3 + 2] = point.z + (vx * (c * a * k - b * s) + vy * (c * b * k + a * s) + vz * (c * c * k + t));
        }
    }

    public static int lerpArgb(int from, int to, float t) {
        float clamped = Math.clamp(t, 0.0F, 1.0F);
        int a0 = (from >>> 24) & 0xFF;
        int r0 = (from >>> 16) & 0xFF;
        int g0 = (from >>> 8) & 0xFF;
        int b0 = from & 0xFF;

        int a1 = (to >>> 24) & 0xFF;
        int r1 = (to >>> 16) & 0xFF;
        int g1 = (to >>> 8) & 0xFF;
        int b1 = to & 0xFF;

        int a = (int) (a0 + (a1 - a0) * clamped);
        int r = (int) (r0 + (r1 - r0) * clamped);
        int g = (int) (g0 + (g1 - g0) * clamped);
        int b = (int) (b0 + (b1 - b0) * clamped);
        return ((a & 0xFF) << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
    }
}
