package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.client.particles.ShootIndicatorParticle;
import com.Polarice3.Goety.client.particles.StretchedGodRayParticle;
import com.Polarice3.Goety.client.particles.WaterStreamParticle;
import com.Polarice3.Goety.client.particles.WindTrailParticle;
import io.github.stannummc.stannum.compat.goety.render.GoetyParticleBatcher;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(
        value = {
                WindTrailParticle.class,
                WaterStreamParticle.class,
                ShootIndicatorParticle.class,
                StretchedGodRayParticle.class
        },
        remap = false
)
public abstract class GoetyParticleBatchMixin {
    @Redirect(
            method = "m_5744_(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;m_109911_()V"
            ),
            remap = false
    )
    private void stannum$deferCustomParticleEndBatch(MultiBufferSource.BufferSource bufferSource) {
        GoetyParticleBatcher.deferEndBatch(bufferSource);
    }
}
