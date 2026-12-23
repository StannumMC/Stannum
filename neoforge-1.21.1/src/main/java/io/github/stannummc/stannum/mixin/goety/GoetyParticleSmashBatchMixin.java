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
            method = "render(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private void stannum$renderBatchedAndFastTrig(
            VertexConsumer ignored, Camera camera, float partialTicks, CallbackInfo ci) {
        if (!GoetyParticleBatcher.BATCH_ENABLED && !GoetyParticleBatcher.FAST_MATH_ENABLED) {
            return;
        }
        MultiBufferSource.BufferSource bufferSource = Minecraft.getInstance().renderBuffers().bufferSource();
        Vec3 camPos = camera.getPosition();
        PoseStack stack = GoetyParticleBatcher.borrowParticlePoseStack();
        stack.pushPose();
        try {
            stack.translate(
                    this.x - camPos.x,
                    this.y - camPos.y,
                    this.z - camPos.z);
            float age = this.age + this.speed + partialTicks;
            Matrix4f poseMatrix = stack.last().pose();
            if (age < this.lifetime) {
                float ringAlpha = Easing.IN_CUBIC.interpolate(
                        Mth.clamp(age / (this.lifetime / 1.25F), 0.0F, 1.0F), 1.0F, 0.0F);
                float radius = Easing.OUT_CUBIC.interpolate(age / this.lifetime, 0.0F, this.width);
                float wallHeight = this.height;
                int rInt = Math.round(this.rCol * 255.0F);
                int gInt = Math.round(this.gCol * 255.0F);
                int bInt = Math.round(this.bCol * 255.0F);
                int bottomColor = FastColor.ARGB32.color(Math.round(ringAlpha * 255.0F), rInt, gInt, bInt);
                int topColor = FastColor.ARGB32.color(0, rInt, gInt, bInt);

                VertexConsumer vc = bufferSource.getBuffer(ModRenderType.DRAGON_RAYS_QUADS);
                float[] cosTable = GoetyParticleBatcher.COS_32;
                float[] sinTable = GoetyParticleBatcher.SIN_32;
                for (int i = 0; i < GoetyParticleBatcher.CIRCLE_SAMPLES; i++) {
                    float cos1 = cosTable[i] * radius;
                    float sin1 = sinTable[i] * radius;
                    float cos2 = GoetyParticleBatcher.NEXT_COS_32[i] * radius;
                    float sin2 = GoetyParticleBatcher.NEXT_SIN_32[i] * radius;

                    vc.addVertex(poseMatrix, cos1, 0.0F, sin1).setColor(bottomColor);
                    vc.addVertex(poseMatrix, cos2, 0.0F, sin2).setColor(bottomColor);
                    vc.addVertex(poseMatrix, cos2, wallHeight, sin2).setColor(topColor);
                    vc.addVertex(poseMatrix, cos1, wallHeight, sin1).setColor(topColor);
                }
            }
        } finally {
            stack.popPose();
        }
        GoetyParticleBatcher.deferEndBatch(bufferSource);
        ci.cancel();
    }
}
