package io.github.stannummc.stannum.mixin.refinedstorage;

import com.google.common.cache.CacheBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = "com.refinedmods.refinedstorage.neoforge.storage.diskdrive.DiskDriveBakedModel", remap = false)
abstract class RefinedStorageDriveModelMixin {
    @Redirect(method = "<init>", at = @At(value = "INVOKE",
            target = "Lcom/google/common/cache/CacheBuilder;newBuilder()Lcom/google/common/cache/CacheBuilder;"),
            require = 0)
    private CacheBuilder<Object, Object> stannum$limitDiskModels() {
        var builder = CacheBuilder.newBuilder();
        return builder.maximumSize(512);
    }
}
