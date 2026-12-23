package io.github.stannummc.stannum.mixin.meteorshower;

import net.minecraft.client.renderer.culling.Frustum;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(value = Frustum.class, remap = false)
public interface MeteorFrustumAccess {
    @Invoker("cubeInFrustum")
    boolean stannum$trailVisible(double minX, double minY, double minZ, double maxX, double maxY, double maxZ);
}
