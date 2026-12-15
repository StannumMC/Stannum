package io.github.stannummc.stannum.mixin.refinedstorage;

import io.github.stannummc.stannum.compat.RefinedStorageCompatibility;
import net.minecraft.core.Direction;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Arrays;

@Pseudo
@Mixin(targets = "com.refinedmods.refinedstorage.render.model.baked.DiskDriveBakedModel$CacheKey", remap = false)
abstract class RefinedStorageModelKeyMixin {
    @Shadow @Final private Direction side;

    @Redirect(method = "equals", at = @At(value = "INVOKE",
            target = "Ljava/util/Arrays;equals([Ljava/lang/Object;[Ljava/lang/Object;)Z"), require = 0)
    private boolean stannum$compareFilledSlots(Object[] first, Object[] second) {
        // Directional quads are produced by the base model and never include a disk.
        return (RefinedStorageCompatibility.DISK_MODEL_1_X && side != null) || Arrays.equals(first, second);
    }

    @Redirect(method = "hashCode", at = @At(value = "INVOKE",
            target = "Ljava/util/Arrays;hashCode([Ljava/lang/Object;)I"), require = 0)
    private int stannum$hashFilledSlots(Object[] slots) {
        return RefinedStorageCompatibility.DISK_MODEL_1_X && side != null ? 0 : Arrays.hashCode(slots);
    }
}
