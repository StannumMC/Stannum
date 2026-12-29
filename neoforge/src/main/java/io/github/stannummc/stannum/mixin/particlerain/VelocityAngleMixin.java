package io.github.stannummc.stannum.mixin.particlerain;

import com.mojang.blaze3d.systems.RenderSystem;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets = "pigcart.particlerain.particle.CustomParticle", remap = false)
abstract class VelocityAngleMixin {
    @Unique private int stannum$xBits, stannum$yBits, stannum$zBits;
    @Unique private float stannum$velocityAngle;
    @Unique private boolean stannum$angleReady;

    @Shadow private static float velocityAngle(Vector3f velocity) { throw new AssertionError(); }

    @Redirect(method = "renderVelocityQuad(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;FLorg/joml/Vector3f;)V",
            at = @At(value = "INVOKE", target = "Lpigcart/particlerain/particle/CustomParticle;velocityAngle(Lorg/joml/Vector3f;)F"),
            require = 0)
    private float stannum$inclination(Vector3f velocity) {
        if (velocity == null || velocity.getClass() != Vector3f.class || !velocity.isFinite()
                || !RenderSystem.isOnRenderThread()) return velocityAngle(velocity);
        int x = Float.floatToRawIntBits(velocity.x);
        int y = Float.floatToRawIntBits(velocity.y);
        int z = Float.floatToRawIntBits(velocity.z);
        if (stannum$angleReady && stannum$xBits == x && stannum$yBits == y && stannum$zBits == z) {
            return stannum$velocityAngle;
        }
        float angle = velocityAngle(velocity);
        stannum$xBits = x;
        stannum$yBits = y;
        stannum$zBits = z;
        stannum$velocityAngle = angle;
        stannum$angleReady = true;
        return angle;
    }
}
