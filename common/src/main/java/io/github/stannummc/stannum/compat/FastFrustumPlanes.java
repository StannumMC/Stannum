package io.github.stannummc.stannum.compat;

import net.minecraft.world.phys.AABB;

/**
 * Direct zero-reflection, zero-allocation fast frustum culling interface implemented on
 * {@link net.minecraft.client.renderer.culling.Frustum} by {@code SubtleEffectsFrustumAccess}.
 */
public interface FastFrustumPlanes {
    /**
     * Uses vanilla's camera-relative float projection. The caller handles the infinite extent sentinel.
     */
    boolean stannum$testAabbFast(AABB aabb);

    /**
     * Scalar visibility test using the same projection without constructing an AABB.
     */
    boolean stannum$testBoxFast(double minX, double minY, double minZ,
                                    double maxX, double maxY, double maxZ);

    /**
     * Direct access to vanilla {@code Frustum.m_113006_(double,double,double,double,double,double)}
     * without allocating an {@code AABB}.
     */
    boolean stannum$testBoxVanilla(double minX, double minY, double minZ,
                                       double maxX, double maxY, double maxZ);
}
