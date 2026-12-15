package io.github.stannummc.stannum.mixin.goetyrevelation;

import io.github.stannummc.stannum.compat.goety.addons.RevelationRenderTypeCache;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import z1gned.goetyrevelation.client.layer.PlayerHaloLayer;

/**
 * Memoizes constant {@code (1.0F, 1.0F)} {@link RenderType#m_110436_} calls in
 * {@link PlayerHaloLayer#render}, restoring render-buffer batching under shaders.
 */
@Mixin(value = PlayerHaloLayer.class, remap = false)
public abstract class GoetyRevelationHaloLayerMixin {

    @Redirect(
            method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/client/player/AbstractClientPlayer;FFFFFF)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/RenderType;m_110436_(Lnet/minecraft/resources/ResourceLocation;FF)Lnet/minecraft/client/renderer/RenderType;"
            ),
            require = 0
    )
    private RenderType stannum$memoizeHaloEnergySwirl(ResourceLocation texture, float u, float v) {
        return RevelationRenderTypeCache.vanillaEnergySwirl(texture, u, v);
    }
}
