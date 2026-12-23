package io.github.stannummc.stannum.mixin.oculus;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexSorting;
import io.github.stannummc.stannum.compat.iris.IrisQuadCenterScratch;
import io.github.stannummc.stannum.compat.iris.IrisQuadSortingAccess;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(value = BufferBuilder.class, remap = false)
abstract class IrisQuadSortingBufferMixin implements IrisQuadSortingAccess {
    @Shadow private Vector3f[] f_166766_;
    @Shadow private int f_85654_;
    @Shadow public abstract void m_277127_(VertexSorting sorting);
    @Shadow private Vector3f[] m_166794_() { throw new AssertionError(); }

    @Unique private IrisQuadCenterScratch stannum$quadScratch;
    @Unique private boolean stannum$reuseQuadCenters;

    @Override
    public void stannum$prepareSegmentSort(VertexSorting sorting) {
        boolean previous = stannum$reuseQuadCenters;
        stannum$reuseQuadCenters = IrisQuadCenterScratch.builtIn(sorting);
        try {
            m_277127_(sorting);
        } finally {
            stannum$reuseQuadCenters = previous;
        }
    }

    @Override
    public Vector3f[] stannum$buildQuadCenters() {
        if (!stannum$reuseQuadCenters) return m_166794_();
        int count = f_85654_ / 4;
        return count > 0 && count <= IrisQuadCenterScratch.MAX_CENTERS
                ? stannum$makeReusedQuadCenters() : m_166794_();
    }

    // postApply substitutes a copy of the upstream loop with reuse limited to this helper.
    @Unique
    private Vector3f[] stannum$makeReusedQuadCenters() {
        return m_166794_();
    }

    @Override
    public Vector3f[] stannum$quadCenters(int count) {
        if (stannum$quadScratch == null) stannum$quadScratch = new IrisQuadCenterScratch();
        return stannum$quadScratch.acquire(count);
    }

    @Override
    public Vector3f[] stannum$detachQuadCenters(Vector3f[] centers) {
        if (stannum$quadScratch == null || !stannum$quadScratch.owns(centers)) return centers;
        Vector3f[] saved = stannum$quadScratch.detach(centers);
        if (f_166766_ == centers) f_166766_ = saved;
        return saved;
    }

    @Override
    public int[] stannum$sortQuadCenters(VertexSorting sorting, Vector3f[] centers) {
        if (stannum$quadScratch != null && stannum$quadScratch.owns(centers)
                && !IrisQuadCenterScratch.builtIn(sorting)) centers = stannum$detachQuadCenters(centers);
        return sorting.m_277065_(centers);
    }
}
