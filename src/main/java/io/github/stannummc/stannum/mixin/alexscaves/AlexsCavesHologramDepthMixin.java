package io.github.stannummc.stannum.mixin.alexscaves;

import com.mojang.blaze3d.pipeline.RenderTarget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = "com.github.alexmodguy.alexscaves.client.render.ACRenderTypes", remap = false)
abstract class AlexsCavesHologramDepthMixin {
    @Redirect(method = "lambda$static$2()V",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/pipeline/RenderTarget;"
                    + "m_83945_(Lcom/mojang/blaze3d/pipeline/RenderTarget;)V"))
    private static void stannum$matchHologramDepth(RenderTarget target, RenderTarget source) {
        // Forge uses the packed depth/stencil format when stencil is enabled.
        if (source.isStencilEnabled() && !target.isStencilEnabled()) {
            target.enableStencil();
        }
        target.m_83945_(source);
    }
}
