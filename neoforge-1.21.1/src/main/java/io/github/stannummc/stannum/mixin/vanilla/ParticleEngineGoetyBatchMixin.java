package io.github.stannummc.stannum.mixin.vanilla;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.stannummc.stannum.compat.goety.render.GoetyParticleBatcher;
import java.util.function.Predicate;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.culling.Frustum;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ParticleEngine.class)
abstract class ParticleEngineGoetyBatchMixin {
    @Unique private static final String RENDER = "render(Lnet/minecraft/client/renderer/LightTexture;"
            + "Lnet/minecraft/client/Camera;FLnet/minecraft/client/renderer/culling/Frustum;Ljava/util/function/Predicate;)V";

    @WrapMethod(method = RENDER)
    private void stannum$renderParticles(LightTexture light, Camera camera, float partialTick,
                                         Frustum frustum, Predicate<ParticleRenderType> filter, Operation<Void> original) {
        boolean started = GoetyParticleBatcher.beginParticleEngineRender();
        boolean completed = false;
        try {
            original.call(light, camera, partialTick, frustum, filter);
            completed = true;
        } finally {
            if (started) GoetyParticleBatcher.endParticleEngineRender(completed);
        }
    }

    // NeoForge draws each particle type separately. Drain the shared buffer before that type is submitted.
    @Inject(method = RENDER, at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/vertex/BufferBuilder;build()Lcom/mojang/blaze3d/vertex/MeshData;"))
    private void stannum$flushGoety(CallbackInfo callback) {
        GoetyParticleBatcher.flushBeforeDraw();
    }
}
