package io.github.stannummc.stannum.mixin.revelationfix;

import com.mega.revelationfix.client.renderer.entity.TheEndHellfireRenderer;
import io.github.stannummc.stannum.compat.goety.addons.RevelationRenderTypeCache;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Memoizes constant {@code (1.0F, 1.0F)} {@code energySwirl} calls in
 * {@link TheEndHellfireRenderer#render} across both {@code RenderType.m_110436_} and
 * {@code GRRenderTypes.m_110436_}.
 */
@Pseudo
@Mixin(value = TheEndHellfireRenderer.class, remap = false)
public abstract class RevelationFixHellfireRenderMixin {

    @Redirect(
            method = "render(Lcom/Polarice3/Goety/common/entities/projectiles/Hellfire;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/RenderType;m_110436_(Lnet/minecraft/resources/ResourceLocation;FF)Lnet/minecraft/client/renderer/RenderType;"
            ),
            require = 0
    )
    private RenderType stannum$memoizeVanillaHellfireSwirl(ResourceLocation texture, float u, float v) {
        return RevelationRenderTypeCache.vanillaEnergySwirl(texture, u, v);
    }

    @Redirect(
            method = "render(Lcom/Polarice3/Goety/common/entities/projectiles/Hellfire;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mega/revelationfix/client/citadel/GRRenderTypes;m_110436_(Lnet/minecraft/resources/ResourceLocation;FF)Lnet/minecraft/client/renderer/RenderType;"
            ),
            require = 0
    )
    private RenderType stannum$memoizeGrHellfireSwirl(ResourceLocation texture, float u, float v) {
        return RevelationRenderTypeCache.grEnergySwirl(texture, u, v);
    }
}
