package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.client.particles.GroundCircleParticle;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.stannummc.stannum.compat.goety.render.GoetyParticleBatcher;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Consumer;

@Mixin(value = GroundCircleParticle.class, remap = false)
public abstract class GoetyParticleGroundCircleMixin extends TextureSheetParticle {
    @Shadow
    @Final
    public static Vector3f ROTATION_VECTOR;

    @Shadow
    @Final
    public static Vector3f TRANSFORM_VECTOR;

    @Shadow
    public abstract void makeCornerVertex(
            VertexConsumer consumer, Vector3f pos, float u, float v, int light);

    protected GoetyParticleGroundCircleMixin(ClientLevel level, double x, double y, double z) {
        super(level, x, y, z);
    }

    @Inject(
            method = "renderRotatedParticle(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;FLjava/util/function/Consumer;)V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private void stannum$renderRotatedParticleZeroAlloc(
            VertexConsumer consumer,
            Camera camera,
            float partialTicks,
            Consumer<Quaternionf> rotator,
            CallbackInfo ci) {
        if (!GoetyParticleBatcher.FAST_MATH_ENABLED) {
            return;
        }
        Vec3 camPos = camera.m_90583_();
        float f = (float) (Mth.m_14139_(partialTicks, this.f_107209_, this.f_107212_) - camPos.f_82479_);
        float f1 = (float) (Mth.m_14139_(partialTicks, this.f_107210_, this.f_107213_) - camPos.f_82480_);
        float f2 = (float) (Mth.m_14139_(partialTicks, this.f_107211_, this.f_107214_) - camPos.f_82481_);

        Quaternionf quaternionf = GoetyParticleBatcher.borrowScratchQuaternion()
                .setAngleAxis(0.0F, ROTATION_VECTOR.x(), ROTATION_VECTOR.y(), ROTATION_VECTOR.z());
        rotator.accept(quaternionf);
        quaternionf.transform(TRANSFORM_VECTOR);

        Vector3f[] quad = GoetyParticleBatcher.borrowGroundCircleQuad();
        float quadSize = this.m_5902_(partialTicks);
        for (int i = 0; i < 4; i++) {
            Vector3f v = quad[i];
            v.rotate(quaternionf);
            v.mul(quadSize);
            v.add(f, f1, f2);
        }

        int light = this.m_6355_(partialTicks);
        float u0 = this.m_5970_();
        float u1 = this.m_5952_();
        float v0 = this.m_5951_();
        float v1 = this.m_5950_();
        this.makeCornerVertex(consumer, quad[0], u1, v1, light);
        this.makeCornerVertex(consumer, quad[1], u1, v0, light);
        this.makeCornerVertex(consumer, quad[2], u0, v0, light);
        this.makeCornerVertex(consumer, quad[3], u0, v1, light);
        ci.cancel();
    }
}
