package io.github.stannummc.stannum.mixin.refinedstorage;

import com.google.common.cache.CacheBuilder;
import io.github.stannummc.stannum.compat.RefinedStorageCompatibility;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = "com.refinedmods.refinedstorage.render.model.baked.DiskDriveBakedModel", remap = false)
abstract class RefinedStorageDriveModelMixin {
    @Redirect(method = "<init>", at = @At(value = "INVOKE",
            target = "Lcom/google/common/cache/CacheBuilder;newBuilder()Lcom/google/common/cache/CacheBuilder;"),
            require = 0)
    private CacheBuilder<Object, Object> stannum$limitDiskModels() {
        var builder = CacheBuilder.newBuilder();
        return RefinedStorageCompatibility.DISK_MODEL_1_X ? builder.maximumSize(512) : builder;
    }
}
