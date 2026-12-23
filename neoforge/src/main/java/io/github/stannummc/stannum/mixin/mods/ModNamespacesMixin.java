package io.github.stannummc.stannum.mixin.mods;

import io.github.stannummc.stannum.compat.ModNamespaces;
import java.io.InputStream;
import java.nio.file.Path;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.resources.IoSupplier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PathPackResources.class)
abstract class ModNamespacesMixin {
    @Unique private volatile ModNamespaces stannum$namespaces;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void stannum$open(PackLocationInfo info, Path root, CallbackInfo ci) {
        stannum$namespaces = ModNamespaces.forRoot(root);
    }

    @Inject(method = "getResource(Lnet/minecraft/server/packs/PackType;Lnet/minecraft/resources/ResourceLocation;)"
            + "Lnet/minecraft/server/packs/resources/IoSupplier;", at = @At("HEAD"), cancellable = true)
    private void stannum$lookup(PackType type, ResourceLocation id, CallbackInfoReturnable<IoSupplier<InputStream>> cir) {
        var index = stannum$namespaces;
        if (index == null || type == null || id == null) return;
        var dir = index.directory(type, id.getNamespace());
        if (dir == null) return;
        if (dir.missing()) {
            // Preserve vanilla diagnostics for malformed paths, including paths allowed by ETF.
            if (net.minecraft.FileUtil.decomposePath(id.getPath()).result().isPresent()) cir.setReturnValue(null);
            return;
        }
        cir.setReturnValue(PathPackResources.getResource(id, dir.path()));
    }

    @Inject(method = "listResources", at = @At("HEAD"), cancellable = true)
    private void stannum$list(PackType type, String namespace, String prefix, PackResources.ResourceOutput output,
                               CallbackInfo ci) {
        var index = stannum$namespaces;
        if (index == null || namespace == null || prefix == null || type == null) return;
        var dir = index.directory(type, namespace);
        if (dir != null && dir.missing() && net.minecraft.FileUtil.decomposePath(prefix).result().isPresent()) ci.cancel();
    }

    @Inject(method = "close", at = @At("RETURN"))
    private void stannum$close(CallbackInfo ci) {
        stannum$namespaces = null;
    }
}
