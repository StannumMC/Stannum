package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.client.particles.GodRayParticle;
import io.github.stannummc.stannum.compat.goety.render.GoetyParticleBatcher;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(value = GodRayParticle.class, remap = false)
public abstract class GoetyParticleGodRayLegacyMixin {
    @Redirect(
            method = "m_5744_(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;m_109911_()V"
            ),
            remap = false
    )
    private void stannum$deferLegacyGodRayEndBatch(MultiBufferSource.BufferSource bufferSource) {
        GoetyParticleBatcher.deferEndBatch(bufferSource);
    }
}
