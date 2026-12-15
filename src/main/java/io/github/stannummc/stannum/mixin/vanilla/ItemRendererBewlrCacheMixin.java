package io.github.stannummc.stannum.mixin.vanilla;

import io.github.stannummc.stannum.compat.CustomBewlrCache;
import io.github.stannummc.stannum.compat.goety.GoetyLifecycleBridge;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ItemRenderer.class, remap = false)
public abstract class ItemRendererBewlrCacheMixin {
    @Redirect(
            method = "m_115143_(Lnet/minecraft/world/item/ItemStack;"
                    + "Lnet/minecraft/world/item/ItemDisplayContext;Z"
                    + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                    + "Lnet/minecraft/client/renderer/MultiBufferSource;II"
                    + "Lnet/minecraft/client/resources/model/BakedModel;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraftforge/client/extensions/common/IClientItemExtensions;"
                            + "getCustomRenderer()Lnet/minecraft/client/renderer/BlockEntityWithoutLevelRenderer;"
            ),
            require = 0
    )
    private BlockEntityWithoutLevelRenderer stannum$resolveCachedCustomRenderer(
            IClientItemExtensions extensions) {
        return CustomBewlrCache.resolve(extensions);
    }

    @Inject(method = "m_6213_(Lnet/minecraft/server/packs/resources/ResourceManager;)V",
            at = @At("HEAD"), require = 0)
    private void stannum$clearCachedCustomRenderers(ResourceManager resourceManager, CallbackInfo ci) {
        CustomBewlrCache.invalidate();
        GoetyLifecycleBridge.onResourceReload();
    }
}
