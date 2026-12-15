package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.client.particles.LightningEffect;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.stannummc.stannum.compat.goety.render.GoetyEntityRenderTracker;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderBuffers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = LightningEffect.class, remap = false)
public abstract class GoetyParticleLightningMixin {
    @Inject(method = "onWorldRenderLast", at = @At("HEAD"), cancellable = true, remap = false)
    private static void stannum$cancelWhenNoActiveLightning(
            Camera camera,
            float partialTicks,
            PoseStack poseStack,
            RenderBuffers buffers,
            CallbackInfo ci) {
        if (!GoetyEntityRenderTracker.LIGHTNING_IDLE_ENABLED) {
            return;
        }
        if (Minecraft.m_91087_().f_91073_ == null || GoetyEntityRenderTracker.isLightningEmpty()) {
            ci.cancel();
        }
    }
}
