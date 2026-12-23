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
@Mixin(targets = "com.Polarice3.Goety.client.particles.SphereExplodeParticle", remap = false)
public abstract class GoetyParticleSphereExplodeMixin extends Particle {
    @Shadow
    private float size;

    protected GoetyParticleSphereExplodeMixin(ClientLevel level, double x, double y, double z) {
        super(level, x, y, z);
    }

    @Inject(
            method = "render(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private void stannum$renderBatchedAndHoistSphereMath(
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
            float age = this.age + partialTicks;
            Matrix4f poseMatrix = stack.last().pose();
            if (age < this.lifetime) {
                float life = this.lifetime;
                float fifthLife = life / 5.0F;
                float alpha = age < fifthLife
                        ? Easing.OUT_QUART.interpolate(age / fifthLife, 0.0F, 1.0F)
                        : Easing.OUT_CUBIC.interpolate(
                                Mth.clamp((age - fifthLife) / fifthLife, 0.0F, 1.0F), 1.0F, 0.0F);
                float sphereRadius = Easing.OUT_SINE.interpolate(age / life, this.size * 0.5F, this.size);
                int sphereColor = FastColor.ARGB32.color(
                        Math.round(alpha * 255.0F),
                        Math.round(this.rCol * 255.0F),
                        Math.round(this.gCol * 255.0F),
                        Math.round(this.bCol * 255.0F));

                VertexConsumer vc = bufferSource.getBuffer(ModRenderType.DRAGON_RAYS_QUADS);
                if (alpha > 0.0F) {
                    float[] heights = GoetyParticleBatcher.computeSphereHeights(sphereRadius);
                    float[] radii = GoetyParticleBatcher.computeSphereRadii(sphereRadius, heights);
                    float[] cosTable = GoetyParticleBatcher.COS_32;
                    float[] sinTable = GoetyParticleBatcher.SIN_32;
                    for (int i = 0; i < GoetyParticleBatcher.CIRCLE_SAMPLES; i++) {
                        float cos1 = cosTable[i];
                        float sin1 = sinTable[i];
                        float cos2 = GoetyParticleBatcher.NEXT_COS_32[i];
                        float sin2 = GoetyParticleBatcher.NEXT_SIN_32[i];
                        for (int j = 0; j < GoetyParticleBatcher.SPHERE_HEIGHT_SAMPLES; j++) {
                            float h1 = heights[j];
                            float h2 = heights[j + 1];
                            float r1 = radii[j];
                            float r2 = radii[j + 1];

                            vc.addVertex(poseMatrix, cos1 * r1, h1, sin1 * r1).setColor(sphereColor);
                            vc.addVertex(poseMatrix, cos2 * r1, h1, sin2 * r1).setColor(sphereColor);
                            vc.addVertex(poseMatrix, cos2 * r2, h2, sin2 * r2).setColor(sphereColor);
                            vc.addVertex(poseMatrix, cos1 * r2, h2, sin1 * r2).setColor(sphereColor);

                            vc.addVertex(poseMatrix, cos1 * r1, -h1, sin1 * r1).setColor(sphereColor);
                            vc.addVertex(poseMatrix, cos2 * r1, -h1, sin2 * r1).setColor(sphereColor);
                            vc.addVertex(poseMatrix, cos2 * r2, -h2, sin2 * r2).setColor(sphereColor);
                            vc.addVertex(poseMatrix, cos1 * r2, -h2, sin1 * r2).setColor(sphereColor);
                        }
                    }
                }
            }
        } finally {
            stack.popPose();
        }
        GoetyParticleBatcher.deferEndBatch(bufferSource);
        ci.cancel();
    }
}
