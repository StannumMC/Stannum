package io.github.stannummc.stannum.mixin.vanilla;

import io.github.stannummc.stannum.compat.FastFrustumPlanes;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Exposes vanilla's scalar visibility check without creating an AABB or comparing its sentinel. */
@Mixin(value = Frustum.class, remap = false)
public abstract class SubtleEffectsFrustumAccess implements FastFrustumPlanes {
    @Shadow
    private boolean m_113006_(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        throw new AssertionError();
    }

    @Override
    public boolean stannum$testAabbFast(AABB aabb) {
        return this.m_113006_(aabb.f_82288_, aabb.f_82289_, aabb.f_82290_,
                aabb.f_82291_, aabb.f_82292_, aabb.f_82293_);
    }

    @Override
    public boolean stannum$testBoxFast(double minX, double minY, double minZ,
                                       double maxX, double maxY, double maxZ) {
        return this.m_113006_(minX, minY, minZ, maxX, maxY, maxZ);
    }

    @Override
    public boolean stannum$testBoxVanilla(double minX, double minY, double minZ,
                                          double maxX, double maxY, double maxZ) {
        return this.m_113006_(minX, minY, minZ, maxX, maxY, maxZ);
    }
}
