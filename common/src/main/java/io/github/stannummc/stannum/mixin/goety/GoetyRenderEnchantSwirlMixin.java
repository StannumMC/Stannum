package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.client.render.ModRenderType;
import io.github.stannummc.stannum.compat.goety.render.GoetyRenderFrameCache;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(value = ModRenderType.class, remap = false)
public abstract class GoetyRenderEnchantSwirlMixin {
    @Inject(
            method = "enchantSwirl(Lnet/minecraft/resources/ResourceLocation;Lnet/minecraft/resources/ResourceLocation;FFFF)Lnet/minecraft/client/renderer/RenderType;",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private static void stannum$lookupCachedFrameEnchantSwirl(
            ResourceLocation swirl,
            ResourceLocation mask,
            float u,
            float v,
            float scaleU,
            float scaleV,
            CallbackInfoReturnable<RenderType> cir) {
        RenderType cached = GoetyRenderFrameCache.lookupFrameEnchantSwirl(
                swirl, mask, u, v, scaleU, scaleV);
        if (cached != null) {
            cir.setReturnValue(cached);
        }
    }

    @Inject(
            method = "enchantSwirl(Lnet/minecraft/resources/ResourceLocation;Lnet/minecraft/resources/ResourceLocation;FFFF)Lnet/minecraft/client/renderer/RenderType;",
            at = @At("RETURN"),
            remap = false
    )
    private static void stannum$storeFrameEnchantSwirl(
            ResourceLocation swirl,
            ResourceLocation mask,
            float u,
            float v,
            float scaleU,
            float scaleV,
            CallbackInfoReturnable<RenderType> cir) {
        GoetyRenderFrameCache.storeFrameEnchantSwirl(
                swirl, mask, u, v, scaleU, scaleV, cir.getReturnValue());
    }

    @Redirect(
            method = "lambda$enchantSwirl$18",
            at = @At(value = "NEW", target = "()Lorg/joml/Matrix4f;"),
            require = 0,
            remap = false
    )
    private static Matrix4f stannum$reuseSwirlTextureMatrix() {
        return GoetyRenderFrameCache.borrowSwirlScratchMatrix();
    }
}
