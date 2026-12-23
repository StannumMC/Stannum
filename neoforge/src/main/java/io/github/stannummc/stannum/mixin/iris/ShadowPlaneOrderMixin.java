package io.github.stannummc.stannum.mixin.iris;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(targets = "net.irisshaders.iris.shadows.frustum.advanced.AdvancedShadowCullingFrustum", remap = false)
abstract class ShadowPlaneOrderMixin {
    @Shadow @Final private float[][] planes;
    @Shadow private int planeCount;
    @Unique private int stannum$lastReject;

    /** @author Stannum
     *  @reason Use the same plane order for all boolean section tests. */
    @Overwrite
    public boolean testSection(float x, float y, float z) {
        return stannum$visible(x - 9.125f, y - 9.125f, z - 9.125f, x + 9.125f, y + 9.125f, z + 9.125f);
    }

    /** @author Stannum
     *  @reason Expanded sections share the rejecting plane with adjacent sections. */
    @Overwrite
    public boolean testSectionExpanded(float x, float y, float z, float extend) {
        return stannum$visible(x - extend, y - extend, z - extend, x + extend, y + extend, z + extend);
    }

    /** @author Stannum
     *  @reason Try the last rejecting plane first, leaving the tri-state intersection test alone. */
    @Overwrite
    public boolean checkCornerVisibilityBool(float x, float y, float z, float maxX, float maxY, float maxZ) {
        return stannum$visible(x, y, z, maxX, maxY, maxZ);
    }

    @Unique
    private boolean stannum$visible(float x, float y, float z, float maxX, float maxY, float maxZ) {
        int first = stannum$lastReject;
        if (first > 0 && first < planeCount && stannum$outside(planes[first], x, y, z, maxX, maxY, maxZ)) {
            return false;
        }
        for (int i = 0; i < planeCount; i++) {
            if (i != 0 && i == first) continue;
            if (stannum$outside(planes[i], x, y, z, maxX, maxY, maxZ)) {
                stannum$lastReject = i;
                return false;
            }
        }
        return true;
    }

    @Unique
    private static boolean stannum$outside(float[] p, float x, float y, float z, float maxX, float maxY, float maxZ) {
        return Math.fma(p[0], p[0] < 0 ? x : maxX,
                Math.fma(p[1], p[1] < 0 ? y : maxY, p[2] * (p[2] < 0 ? z : maxZ))) < -p[3];
    }
}
