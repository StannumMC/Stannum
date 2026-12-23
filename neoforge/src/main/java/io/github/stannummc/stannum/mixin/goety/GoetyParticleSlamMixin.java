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
                float outerAlpha = Easing.IN_CUBIC.interpolate(
                        Mth.clamp(age / (life / 1.25F), 0.0F, 1.0F), 1.0F, 0.0F);
                float innerAlpha = Easing.IN_CUBIC.interpolate(
                        Mth.clamp(age / (life / 1.75F), 0.0F, 1.0F), 1.0F, 0.0F);
                float fifthLife = life / 5.0F;
                float domeAlpha = age < fifthLife
                        ? Easing.OUT_QUART.interpolate(age / fifthLife, 0.0F, 1.0F)
                        : Easing.OUT_CUBIC.interpolate(
                                Mth.clamp((age - fifthLife) / fifthLife, 0.0F, 1.0F), 1.0F, 0.0F);

                float outerRadius = Easing.OUT_CUBIC.interpolate(age / life, 0.0F, this.size);
                float innerRadius = Easing.OUT_QUART.interpolate(age / life, 0.0F, this.size / 1.5F);
                float sphereRadius = Easing.OUT_SINE.interpolate(age / life, this.size * 0.36F, this.size * 0.48F);
                float ringHeight = this.size * 0.06F;

                int rInt = Math.round(this.rCol * 255.0F);
                int gInt = Math.round(this.gCol * 255.0F);
                int bInt = Math.round(this.bCol * 255.0F);
                int outerBottomColor = FastColor.ARGB32.color(Math.round(outerAlpha * 255.0F), rInt, gInt, bInt);
                int innerBottomColor = FastColor.ARGB32.color(Math.round(innerAlpha * 255.0F), rInt, gInt, bInt);
                int clearTopColor = FastColor.ARGB32.color(0, rInt, gInt, bInt);
                int domeColor = FastColor.ARGB32.color(Math.round(domeAlpha * 255.0F), rInt, gInt, bInt);

                float[] heights = null;
                float[] radii = null;
                if (domeAlpha > 0.0F) {
                    heights = GoetyParticleBatcher.computeSphereHeights(sphereRadius);
                    radii = GoetyParticleBatcher.computeSphereRadii(sphereRadius, heights);
                }

                VertexConsumer vc = bufferSource.getBuffer(ModRenderType.DRAGON_RAYS_QUADS);
                float[] cosTable = GoetyParticleBatcher.COS_32;
                float[] sinTable = GoetyParticleBatcher.SIN_32;
                for (int i = 0; i < GoetyParticleBatcher.CIRCLE_SAMPLES; i++) {
                    float cos1 = cosTable[i];
                    float sin1 = sinTable[i];
                    float cos2 = GoetyParticleBatcher.NEXT_COS_32[i];
                    float sin2 = GoetyParticleBatcher.NEXT_SIN_32[i];

                    vc.addVertex(poseMatrix, cos1 * innerRadius, 0.0F, sin1 * innerRadius).setColor(innerBottomColor);
                    vc.addVertex(poseMatrix, cos2 * innerRadius, 0.0F, sin2 * innerRadius).setColor(innerBottomColor);
                    vc.addVertex(poseMatrix, cos2 * innerRadius, ringHeight, sin2 * innerRadius).setColor(clearTopColor);
                    vc.addVertex(poseMatrix, cos1 * innerRadius, ringHeight, sin1 * innerRadius).setColor(clearTopColor);

                    vc.addVertex(poseMatrix, cos1 * outerRadius, 0.0F, sin1 * outerRadius).setColor(outerBottomColor);
                    vc.addVertex(poseMatrix, cos2 * outerRadius, 0.0F, sin2 * outerRadius).setColor(outerBottomColor);
                    vc.addVertex(poseMatrix, cos2 * outerRadius, ringHeight, sin2 * outerRadius).setColor(clearTopColor);
                    vc.addVertex(poseMatrix, cos1 * outerRadius, ringHeight, sin1 * outerRadius).setColor(clearTopColor);

                    if (heights != null) {
                        for (int j = 0; j < GoetyParticleBatcher.SPHERE_HEIGHT_SAMPLES; j++) {
                            float h1 = heights[j];
                            float h2 = heights[j + 1];
                            float r1 = radii[j];
                            float r2 = radii[j + 1];
                            vc.addVertex(poseMatrix, cos1 * r1, h1, sin1 * r1).setColor(domeColor);
                            vc.addVertex(poseMatrix, cos2 * r1, h1, sin2 * r1).setColor(domeColor);
                            vc.addVertex(poseMatrix, cos2 * r2, h2, sin2 * r2).setColor(domeColor);
                            vc.addVertex(poseMatrix, cos1 * r2, h2, sin1 * r2).setColor(domeColor);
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
