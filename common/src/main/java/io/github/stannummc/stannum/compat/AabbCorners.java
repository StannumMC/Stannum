package io.github.stannummc.stannum.compat;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class AabbCorners {
    private AabbCorners() {}

    public static Vec3[] get(AABB box) {
        double minX = box.f_82288_, minY = box.f_82289_, minZ = box.f_82290_;
        double maxX = box.f_82291_, maxY = box.f_82292_, maxZ = box.f_82293_;
        // Match the upstream POSITIVE, NEGATIVE iteration order on each axis.
        return new Vec3[]{
                new Vec3(maxX, maxY, maxZ), new Vec3(maxX, maxY, minZ),
                new Vec3(maxX, minY, maxZ), new Vec3(maxX, minY, minZ),
                new Vec3(minX, maxY, maxZ), new Vec3(minX, maxY, minZ),
                new Vec3(minX, minY, maxZ), new Vec3(minX, minY, minZ)
        };
    }
}
