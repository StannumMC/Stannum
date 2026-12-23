package io.github.stannummc.stannum.compat;

import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

public final class SubtleEffectsFastCompat {
    private SubtleEffectsFastCompat() {}

    public static boolean isBoxVisibleScalar(Frustum frustum,
                                             double minX, double minY, double minZ,
                                             double maxX, double maxY, double maxZ) {
        if (frustum.getClass() == Frustum.class && frustum instanceof FastFrustumPlanes fast) {
            return fast.stannum$testBoxFast(minX, minY, minZ, maxX, maxY, maxZ);
        }
        return frustum.isVisible(new AABB(minX, minY, minZ, maxX, maxY, maxZ));
    }

    /**
     * Zero-allocation replacement for {@code EntityRenderer.shouldRender} lines 52–57:
     * {@code AABB aabb = entity.getBoundingBoxForCulling().inflate(0.5); if (aabb.hasNaN() || aabb.getSize() == 0.0) aabb = new AABB(x-2..); return frustum.isVisible(aabb);}.
     */
    public static boolean isEntityVisible(Entity entity, Frustum frustum) {
        AABB raw = entity.getBoundingBoxForCulling();
        double minX = raw.minX - 0.5D;
        double minY = raw.minY - 0.5D;
        double minZ = raw.minZ - 0.5D;
        double maxX = raw.maxX + 0.5D;
        double maxY = raw.maxY + 0.5D;
        double maxZ = raw.maxZ + 0.5D;
        if (Double.isNaN(minX) || Double.isNaN(minY) || Double.isNaN(minZ)
                || Double.isNaN(maxX) || Double.isNaN(maxY) || Double.isNaN(maxZ)
                || ((maxX - minX) + (maxY - minY) + (maxZ - minZ)) / 3.0D == 0.0D) {
            double ex = entity.getX();
            double ey = entity.getY();
            double ez = entity.getZ();
            minX = ex - 2.0D; minY = ey - 2.0D; minZ = ez - 2.0D;
            maxX = ex + 2.0D; maxY = ey + 2.0D; maxZ = ez + 2.0D;
        } else if (minX == Double.NEGATIVE_INFINITY
                && minY == Double.NEGATIVE_INFINITY
                && minZ == Double.NEGATIVE_INFINITY
                && maxX == Double.POSITIVE_INFINITY
                && maxY == Double.POSITIVE_INFINITY
                && maxZ == Double.POSITIVE_INFINITY) {
            return frustum.getClass() == Frustum.class
                    || frustum.isVisible(AABB.INFINITE);
        }
        return isBoxVisibleScalar(frustum, minX, minY, minZ, maxX, maxY, maxZ);
    }
}
