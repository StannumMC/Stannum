package io.github.stannummc.stannum.mixin.goety;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.stannummc.stannum.compat.goety.render.GoetyRenderFrameCache;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.Polarice3.Goety.client.render.layer.EnchantLayer", remap = false)
public abstract class GoetyRenderEnchantLayerMixin<T extends LivingEntity, M extends EntityModel<T>>
        extends RenderLayer<T, M> {
    protected GoetyRenderEnchantLayerMixin(RenderLayerParent<T, M> renderer) {
        super(renderer);
    }

    @Inject(
            method = "renderEyes(Lnet/minecraft/world/entity/LivingEntity;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;)V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private void stannum$cachedEnchantEyes(
            T entity, PoseStack poseStack, MultiBufferSource buffer, CallbackInfo ci) {
        if (!GoetyRenderFrameCache.ENABLED) {
            return;
        }
        ResourceLocation eyeTexture = GoetyRenderFrameCache.getEnchantEyeTexture(entity.m_6095_());
        VertexConsumer vc = buffer.m_6299_(RenderType.m_110488_(eyeTexture));
        this.m_117386_().m_7695_(
                poseStack, vc, 15728880, OverlayTexture.f_118083_, 1.0F, 1.0F, 1.0F, 1.0F);
        ci.cancel();
    }
}
