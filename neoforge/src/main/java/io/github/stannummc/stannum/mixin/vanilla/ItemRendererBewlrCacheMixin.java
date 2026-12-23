package io.github.stannummc.stannum.mixin.vanilla;

import io.github.stannummc.stannum.compat.CustomBewlrCache;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ItemRenderer.class, remap = false)
public abstract class ItemRendererBewlrCacheMixin {
    @Redirect(
            method = "render(Lnet/minecraft/world/item/ItemStack;"
                    + "Lnet/minecraft/world/item/ItemDisplayContext;Z"
                    + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                    + "Lnet/minecraft/client/renderer/MultiBufferSource;II"
                    + "Lnet/minecraft/client/resources/model/BakedModel;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/neoforged/neoforge/client/extensions/common/IClientItemExtensions;"
                            + "getCustomRenderer()Lnet/minecraft/client/renderer/BlockEntityWithoutLevelRenderer;"
            ),
            require = 0
    )
    private BlockEntityWithoutLevelRenderer stannum$resolveCachedCustomRenderer(
            IClientItemExtensions extensions) {
        return CustomBewlrCache.resolve(extensions);
    }

    @Inject(method = "onResourceManagerReload(Lnet/minecraft/server/packs/resources/ResourceManager;)V",
            at = @At("HEAD"), require = 0)
    private void stannum$clearCachedCustomRenderers(ResourceManager resourceManager, CallbackInfo ci) {
        if (net.neoforged.fml.ModList.get().isLoaded("cataclysm")) {
            io.github.stannummc.stannum.compat.CataclysmCompat.rendererGeneration++;
        }
        CustomBewlrCache.invalidate();
        if (net.neoforged.fml.ModList.get().isLoaded("goety")) {
            io.github.stannummc.stannum.compat.goety.render.GoetyModelCache.invalidate();
            io.github.stannummc.stannum.compat.goety.render.GoetyRenderFrameCache.clearAll();
        }
        if (net.neoforged.fml.ModList.get().isLoaded("goety_cataclysm")) {
            io.github.stannummc.stannum.compat.goety.addons.GoetyCataclysmCompat.clearRenderCaches();
        }
    }
}
