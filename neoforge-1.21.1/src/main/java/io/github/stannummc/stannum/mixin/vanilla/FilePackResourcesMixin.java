package io.github.stannummc.stannum.mixin.vanilla;

import io.github.stannummc.stannum.resources.ZipNamespaceIndex;
import net.minecraft.server.packs.FilePackResources;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Enumeration;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

@Mixin(value = FilePackResources.class, remap = false)
abstract class FilePackResourcesMixin {
    @org.spongepowered.asm.mixin.Shadow @org.spongepowered.asm.mixin.Final private String prefix;
    @Unique private static final boolean STANNUM_ZIP_INDEX =
            Boolean.parseBoolean(System.getProperty("stannum.zipNamespaceIndex", "true"));
    @Unique private volatile ZipNamespaceIndex stannum$zipIndex;

    @Redirect(method = "listResources(Lnet/minecraft/server/packs/PackType;Ljava/lang/String;Ljava/lang/String;Lnet/minecraft/server/packs/PackResources$ResourceOutput;)V",
            at = @At(value = "INVOKE", target = "Ljava/util/zip/ZipFile;entries()Ljava/util/Enumeration;"))
    private Enumeration<? extends ZipEntry> stannum$skipOtherNamespaces(
            ZipFile archive, PackType type, String namespace, String path, PackResources.ResourceOutput output) {
        int size = archive.size();
        // 1.21 overlays have their own root (e.g. overlays/v2/assets). Preserve vanilla lookup there.
        if (!prefix.isEmpty() || !STANNUM_ZIP_INDEX || size < 128 || size > 32768) {
            return archive.entries();
        }
        ZipNamespaceIndex index = stannum$zipIndex;
        if (index == null || !index.matches(archive)) {
            synchronized (this) {
                index = stannum$zipIndex;
                if (index == null || !index.matches(archive)) {
                    index = new ZipNamespaceIndex(archive);
                    stannum$zipIndex = index;
                }
            }
        }
        // Minecraft still applies its original path, validation and precedence logic.
        return index.entries(type.getDirectory(), namespace);
    }

    @Inject(method = "close()V", at = @At("RETURN"))
    private void stannum$discardClosedIndex(CallbackInfo callback) {
        stannum$zipIndex = null;
    }
}
