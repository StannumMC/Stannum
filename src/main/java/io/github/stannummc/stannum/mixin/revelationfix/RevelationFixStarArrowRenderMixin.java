package io.github.stannummc.stannum.mixin.revelationfix;

import com.mega.revelationfix.client.renderer.entity.StarArrowRenderer;
import io.github.stannummc.stannum.compat.goety.addons.RevelationRenderTypeCache;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Memoizes constant {@code (1.0F, 1.0F)} {@code GRRenderTypes.m_110436_} calls in
 * {@link StarArrowRenderer#render}, restoring draw batching when multiple star arrows are in flight.
 */
@Pseudo
@Mixin(value = StarArrowRenderer.class, remap = false)
public abstract class RevelationFixStarArrowRenderMixin {

    @Redirect(
            method = "render(Lcom/mega/revelationfix/common/entity/projectile/StarArrow;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mega/revelationfix/client/citadel/GRRenderTypes;m_110436_(Lnet/minecraft/resources/ResourceLocation;FF)Lnet/minecraft/client/renderer/RenderType;"
            ),
            require = 0
    )
    private RenderType stannum$memoizeStarArrowEnergySwirl(ResourceLocation texture, float u, float v) {
        return RevelationRenderTypeCache.grEnergySwirl(texture, u, v);
    }
}
