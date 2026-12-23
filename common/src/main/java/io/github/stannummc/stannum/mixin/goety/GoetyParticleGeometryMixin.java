package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.client.particles.GeometricParticle;
import io.github.stannummc.stannum.compat.goety.render.GoetyParticleBatcher;
import net.minecraft.client.Camera;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = GeometricParticle.Geometries.class, remap = false)
public abstract class GoetyParticleGeometryMixin {
    private static final float STANNUM$DEG_TO_RAD = (float) Math.PI / 180.0F;

    @Inject(
            method = "buildBillBoardGeometry(Lnet/minecraft/client/Camera;FDDDDDDFF)[Lorg/joml/Vector3f;",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private static void stannum$billboardGeometryZeroAlloc(
            Camera camera,
            float tickDelta,
            double prevPosX,
            double prevPosY,
            double prevPosZ,
            double x,
            double y,
            double z,
            float scale,
            float rotation,
            CallbackInfoReturnable<Vector3f[]> cir) {
        if (!GoetyParticleBatcher.FAST_MATH_ENABLED) {
            return;
        }
        Vec3 camPos = camera.m_90583_();
        float f = (float) (Mth.m_14139_(tickDelta, prevPosX, x) - camPos.f_82479_);
        float g = (float) (Mth.m_14139_(tickDelta, prevPosY, y) - camPos.f_82480_);
        float h = (float) (Mth.m_14139_(tickDelta, prevPosZ, z) - camPos.f_82481_);
        Quaternionf camRot = camera.m_253121_();
        Quaternionf rollRot = GoetyParticleBatcher.borrowScratchQuaternion()
                .rotationZ(rotation * STANNUM$DEG_TO_RAD);

        Vector3f[] quad = GoetyParticleBatcher.borrowBillboardQuad();
        for (int k = 0; k < 4; k++) {
            Vector3f v = quad[k];
            v.rotate(rollRot);
            v.rotate(camRot);
            v.mul(scale);
            v.add(f, g, h);
        }
        cir.setReturnValue(quad);
    }

    @Inject(
            method = "buildFlatGeometry(Lnet/minecraft/client/Camera;FDDDDDDFF)[Lorg/joml/Vector3f;",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private static void stannum$flatGeometryZeroAlloc(
            Camera camera,
            float tickDelta,
            double prevPosX,
            double prevPosY,
            double prevPosZ,
            double x,
            double y,
            double z,
            float scale,
            float rotation,
            CallbackInfoReturnable<Vector3f[]> cir) {
        if (!GoetyParticleBatcher.FAST_MATH_ENABLED) {
            return;
        }
        Vec3 camPos = camera.m_90583_();
        float f = (float) (Mth.m_14139_(tickDelta, prevPosX, x) - camPos.f_82479_);
        float g = (float) (Mth.m_14139_(tickDelta, prevPosY, y) - camPos.f_82480_);
        float h = (float) (Mth.m_14139_(tickDelta, prevPosZ, z) - camPos.f_82481_);
        Quaternionf yawRot = GoetyParticleBatcher.borrowScratchQuaternion()
                .rotationY(rotation * STANNUM$DEG_TO_RAD);

        Vector3f[] quad = GoetyParticleBatcher.borrowFlatQuad();
        for (int k = 0; k < 4; k++) {
            Vector3f v = quad[k];
            v.rotate(yawRot);
            v.mul(scale);
            v.add(f, g, h);
        }
        cir.setReturnValue(quad);
    }
}
