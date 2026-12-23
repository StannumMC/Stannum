package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.client.render.visual.TrailRenderer;
import com.Polarice3.Goety.utils.TrailEffect;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.stannummc.stannum.compat.goety.render.GoetyParticleBatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = TrailRenderer.class, remap = false)
public abstract class GoetyRenderTrailMixin {
    @Inject(
            method = "render(Lcom/Polarice3/Goety/utils/TrailEffect;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/Polarice3/Goety/utils/TrailEffect$TrailOffsetFunction;ZZFFFFFFFFI)V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private static void stannum$renderTrailScalarZeroAlloc(
            TrailEffect effect,
            VertexConsumer consumer,
            PoseStack stack,
            TrailEffect.TrailOffsetFunction stripFunction,
            boolean solid,
            boolean taperEnd,
            float r1,
            float g1,
            float b1,
            float a1,
            float r2,
            float g2,
            float b2,
            float a2,
            int light,
            CallbackInfo ci) {
        if (!GoetyParticleBatcher.FAST_MATH_ENABLED) {
            return;
        }
        GoetyParticleBatcher.renderTrailFast(
                effect, consumer, stack, stripFunction, solid, taperEnd,
                r1, g1, b1, a1, r2, g2, b2, a2, light);
        ci.cancel();
    }
}
