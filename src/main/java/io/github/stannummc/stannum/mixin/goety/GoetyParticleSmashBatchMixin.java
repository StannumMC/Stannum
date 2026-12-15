package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.client.render.ModRenderType;
import com.Polarice3.Goety.utils.Easing;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.stannummc.stannum.compat.goety.render.GoetyParticleBatcher;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.Polarice3.Goety.client.particles.SmashParticle", remap = false)
public abstract class GoetyParticleSmashBatchMixin extends Particle {
    @Shadow
    private float width;

    @Shadow
    private float height;

    @Shadow
    private float speed;

    protected GoetyParticleSmashBatchMixin(ClientLevel level, double x, double y, double z) {
        super(level, x, y, z);
    }

    @Inject(
            method = "m_5744_(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private void stannum$renderBatchedAndFastTrig(
            VertexConsumer ignored, Camera camera, float partialTicks, CallbackInfo ci) {
        if (!GoetyParticleBatcher.BATCH_ENABLED && !GoetyParticleBatcher.FAST_MATH_ENABLED) {
            return;
        }
        MultiBufferSource.BufferSource bufferSource = Minecraft.m_91087_().m_91269_().m_110104_();
        Vec3 camPos = camera.m_90583_();
        PoseStack stack = GoetyParticleBatcher.borrowParticlePoseStack();
        stack.m_85836_();
        stack.m_85837_(
                this.f_107212_ - camPos.f_82479_,
                this.f_107213_ - camPos.f_82480_,
                this.f_107214_ - camPos.f_82481_);
        float age = this.f_107224_ + this.speed + partialTicks;
        Matrix4f poseMatrix = stack.m_85850_().m_252922_();
        if (age < this.f_107225_) {
            float ringAlpha = Easing.IN_CUBIC.interpolate(
                    Mth.m_14036_(age / (this.f_107225_ / 1.25F), 0.0F, 1.0F), 1.0F, 0.0F);
            float radius = Easing.OUT_CUBIC.interpolate(age / this.f_107225_, 0.0F, this.width);
            float wallHeight = this.height;
            int rInt = Math.round(this.f_107227_ * 255.0F);
            int gInt = Math.round(this.f_107228_ * 255.0F);
            int bInt = Math.round(this.f_107229_ * 255.0F);
            int bottomColor = FastColor.ARGB32.m_13660_(Math.round(ringAlpha * 255.0F), rInt, gInt, bInt);
            int topColor = FastColor.ARGB32.m_13660_(0, rInt, gInt, bInt);

            VertexConsumer vc = bufferSource.m_6299_(ModRenderType.DRAGON_RAYS_QUADS);
            float[] cosTable = GoetyParticleBatcher.COS_32;
            float[] sinTable = GoetyParticleBatcher.SIN_32;
            for (int i = 0; i < GoetyParticleBatcher.CIRCLE_SAMPLES; i++) {
                float cos1 = cosTable[i] * radius;
                float sin1 = sinTable[i] * radius;
                float cos2 = cosTable[i + 1] * radius;
                float sin2 = sinTable[i + 1] * radius;

                vc.m_252986_(poseMatrix, cos1, 0.0F, sin1).m_193479_(bottomColor).m_5752_();
                vc.m_252986_(poseMatrix, cos2, 0.0F, sin2).m_193479_(bottomColor).m_5752_();
                vc.m_252986_(poseMatrix, cos2, wallHeight, sin2).m_193479_(topColor).m_5752_();
                vc.m_252986_(poseMatrix, cos1, wallHeight, sin1).m_193479_(topColor).m_5752_();
            }
        }
        stack.m_85849_();
        GoetyParticleBatcher.deferEndBatch(bufferSource);
        ci.cancel();
    }
}
