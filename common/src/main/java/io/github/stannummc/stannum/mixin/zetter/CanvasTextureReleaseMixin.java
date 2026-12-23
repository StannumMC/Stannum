package io.github.stannummc.stannum.mixin.zetter;

import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "me.dantaeusb.zetter.client.renderer.CanvasRenderer$Instance", remap = false)
abstract class CanvasTextureReleaseMixin {
    @Unique private TextureManager stannum$textureManager;
    @Unique private ResourceLocation stannum$textureId;

    @Redirect(method = "<init>(Lme/dantaeusb/zetter/client/renderer/CanvasRenderer;Ljava/lang/String;IILme/dantaeusb/zetter/storage/AbstractCanvasData$Resolution;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/texture/TextureManager;m_118490_(Ljava/lang/String;Lnet/minecraft/client/renderer/texture/DynamicTexture;)Lnet/minecraft/resources/ResourceLocation;"))
    private ResourceLocation stannum$rememberCanvasTexture(TextureManager manager, String name, DynamicTexture texture) {
        ResourceLocation id = manager.m_118490_(name, texture);
        this.stannum$textureManager = manager;
        this.stannum$textureId = id;
        return id;
    }

    @Inject(method = "close()V", at = @At("HEAD"), cancellable = true)
    private void stannum$releaseCanvasTexture(CallbackInfo ci) {
        TextureManager manager = this.stannum$textureManager;
        if (manager == null) return;
        ResourceLocation id = this.stannum$textureId;
        if (id != null) {
            manager.m_118513_(id);
            this.stannum$textureId = null;
        }
        ci.cancel();
    }
}
