package io.github.stannummc.stannum.mixin.etf;

import io.github.stannummc.stannum.compat.EmfEtfCacheCompat;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = "traben.entity_texture_features.utils.ETFUtils2", remap = false)
abstract class EtfAllocFixMixin {
    @Redirect(method = "res", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/resources/ResourceLocation;parse(Ljava/lang/String;)Lnet/minecraft/resources/ResourceLocation;"))
    private static ResourceLocation stannum$parse(String path) {
        return EmfEtfCacheCompat.cachedRes(path);
    }

    @Redirect(method = "res", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/resources/ResourceLocation;fromNamespaceAndPath(Ljava/lang/String;Ljava/lang/String;)Lnet/minecraft/resources/ResourceLocation;"))
    private static ResourceLocation stannum$location(String namespace, String path) {
        return EmfEtfCacheCompat.cachedRes(namespace, path);
    }
}
