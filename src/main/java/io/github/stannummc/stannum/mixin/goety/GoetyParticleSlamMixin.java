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
@Mixin(targets = "com.Polarice3.Goety.client.particles.SlamParticle", remap = false)
public abstract class GoetyParticleSlamMixin extends Particle {
    @Shadow
    private float size;

    protected GoetyParticleSlamMixin(ClientLevel level, double x, double y, double z) {
        super(level, x, y, z);
    }

    @Inject(
            method = "m_5744_(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private void stannum$renderBatchedAndHoistSphereMath(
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
        float age = this.f_107224_ + partialTicks;
        Matrix4f poseMatrix = stack.m_85850_().m_252922_();
        if (age < this.f_107225_) {
            float life = this.f_107225_;
            float outerAlpha = Easing.IN_CUBIC.interpolate(
                    Mth.m_14036_(age / (life / 1.25F), 0.0F, 1.0F), 1.0F, 0.0F);
            float innerAlpha = Easing.IN_CUBIC.interpolate(
                    Mth.m_14036_(age / (life / 1.75F), 0.0F, 1.0F), 1.0F, 0.0F);
            float fifthLife = life / 5.0F;
            float domeAlpha = age < fifthLife
                    ? Easing.OUT_QUART.interpolate(age / fifthLife, 0.0F, 1.0F)
                    : Easing.OUT_CUBIC.interpolate(
                            Mth.m_14036_((age - fifthLife) / fifthLife, 0.0F, 1.0F), 1.0F, 0.0F);

            float outerRadius = Easing.OUT_CUBIC.interpolate(age / life, 0.0F, this.size);
            float innerRadius = Easing.OUT_QUART.interpolate(age / life, 0.0F, this.size / 1.5F);
            float sphereRadius = Easing.OUT_SINE.interpolate(age / life, this.size * 0.36F, this.size * 0.48F);
            float ringHeight = this.size * 0.06F;

            int rInt = Math.round(this.f_107227_ * 255.0F);
            int gInt = Math.round(this.f_107228_ * 255.0F);
            int bInt = Math.round(this.f_107229_ * 255.0F);
            int outerBottomColor = FastColor.ARGB32.m_13660_(Math.round(outerAlpha * 255.0F), rInt, gInt, bInt);
            int innerBottomColor = FastColor.ARGB32.m_13660_(Math.round(innerAlpha * 255.0F), rInt, gInt, bInt);
            int clearTopColor = FastColor.ARGB32.m_13660_(0, rInt, gInt, bInt);
            int domeColor = FastColor.ARGB32.m_13660_(Math.round(domeAlpha * 255.0F), rInt, gInt, bInt);

            float[] heights = null;
            float[] radii = null;
            if (domeAlpha > 0.0F) {
                heights = GoetyParticleBatcher.computeSphereHeights(sphereRadius);
                radii = GoetyParticleBatcher.computeSphereRadii(sphereRadius, heights);
            }

            VertexConsumer vc = bufferSource.m_6299_(ModRenderType.DRAGON_RAYS_QUADS);
            float[] cosTable = GoetyParticleBatcher.COS_32;
            float[] sinTable = GoetyParticleBatcher.SIN_32;
            for (int i = 0; i < GoetyParticleBatcher.CIRCLE_SAMPLES; i++) {
                float cos1 = cosTable[i];
                float sin1 = sinTable[i];
                float cos2 = cosTable[i + 1];
                float sin2 = sinTable[i + 1];

                vc.m_252986_(poseMatrix, cos1 * innerRadius, 0.0F, sin1 * innerRadius).m_193479_(innerBottomColor).m_5752_();
                vc.m_252986_(poseMatrix, cos2 * innerRadius, 0.0F, sin2 * innerRadius).m_193479_(innerBottomColor).m_5752_();
                vc.m_252986_(poseMatrix, cos2 * innerRadius, ringHeight, sin2 * innerRadius).m_193479_(clearTopColor).m_5752_();
                vc.m_252986_(poseMatrix, cos1 * innerRadius, ringHeight, sin1 * innerRadius).m_193479_(clearTopColor).m_5752_();

                vc.m_252986_(poseMatrix, cos1 * outerRadius, 0.0F, sin1 * outerRadius).m_193479_(outerBottomColor).m_5752_();
                vc.m_252986_(poseMatrix, cos2 * outerRadius, 0.0F, sin2 * outerRadius).m_193479_(outerBottomColor).m_5752_();
                vc.m_252986_(poseMatrix, cos2 * outerRadius, ringHeight, sin2 * outerRadius).m_193479_(clearTopColor).m_5752_();
                vc.m_252986_(poseMatrix, cos1 * outerRadius, ringHeight, sin1 * outerRadius).m_193479_(clearTopColor).m_5752_();

                if (heights != null) {
                    for (int j = 0; j < GoetyParticleBatcher.SPHERE_HEIGHT_SAMPLES; j++) {
                        float h1 = heights[j];
                        float h2 = heights[j + 1];
                        float r1 = radii[j];
                        float r2 = radii[j + 1];
                        vc.m_252986_(poseMatrix, cos1 * r1, h1, sin1 * r1).m_193479_(domeColor).m_5752_();
                        vc.m_252986_(poseMatrix, cos2 * r1, h1, sin2 * r1).m_193479_(domeColor).m_5752_();
                        vc.m_252986_(poseMatrix, cos2 * r2, h2, sin2 * r2).m_193479_(domeColor).m_5752_();
                        vc.m_252986_(poseMatrix, cos1 * r2, h2, sin1 * r2).m_193479_(domeColor).m_5752_();
                    }
                }
            }
        }
        stack.m_85849_();
        GoetyParticleBatcher.deferEndBatch(bufferSource);
        ci.cancel();
    }
}
