package io.github.stannummc.stannum.mixin.oculus;

import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Pseudo
@Mixin(targets = "net.irisshaders.iris.shadows.frustum.advanced.AdvancedShadowCullingFrustum", remap = false)
abstract class ShadowPlaneOrderMixin {
    @Shadow @Final private Vector4f[] planes;
    @Shadow private int planeCount;
    @Unique private int stannum$lastRejectingPlane;

    @Unique
    private int stannum$checkShadowPlanes(float xMin, float yMin, float zMin,
                                          float xMax, float yMax, float zMax) {
        int first = stannum$lastRejectingPlane;
        if (first != 0 && first < planeCount
                && stannum$outside(planes[first], xMin, yMin, zMin, xMax, yMax, zMax)) return 0;
        for (int i = 0; i < planeCount; i++) {
            if (i != first || first == 0) {
                if (stannum$outside(planes[i], xMin, yMin, zMin, xMax, yMax, zMax)) {
                    stannum$lastRejectingPlane = i;
                    return 0;
                }
            }
        }
        stannum$lastRejectingPlane = 0;
        return 2;
    }

    @Unique
    private static boolean stannum$outside(Vector4f plane, float xMin, float yMin, float zMin,
                                           float xMax, float yMax, float zMax) {
        float x = plane.x();
        float y = plane.y();
        float z = plane.z();
        float dot = org.joml.Math.fma(x, x < 0.0f ? xMin : xMax,
                org.joml.Math.fma(y, y < 0.0f ? yMin : yMax, z * (z < 0.0f ? zMin : zMax)));
        return dot < -plane.w();
    }
}
