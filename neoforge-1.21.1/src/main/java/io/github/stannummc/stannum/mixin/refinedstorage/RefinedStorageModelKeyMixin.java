package io.github.stannummc.stannum.mixin.refinedstorage;

import com.refinedmods.refinedstorage.api.storage.StorageState;
import com.refinedmods.refinedstorage.common.storage.Disk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Arrays;

@Pseudo
@Mixin(targets = "com.refinedmods.refinedstorage.neoforge.storage.diskdrive.DiskDriveBakedModel$CacheKey", remap = false)
abstract class RefinedStorageModelKeyMixin {
    @Shadow @Final private boolean withInactiveLed;

    // The item determines the geometry. Only NONE and an inactive LED change what gets drawn.
    @Unique
    private int stannum$appearance(Disk disk) {
        if (disk.state() == StorageState.NONE) return 0;
        return withInactiveLed && disk.state() == StorageState.INACTIVE ? 2 : 1;
    }

    @Redirect(method = "equals", at = @At(value = "INVOKE",
            target = "Ljava/util/Arrays;equals([Ljava/lang/Object;[Ljava/lang/Object;)Z"))
    private boolean stannum$compareSlots(Object[] left, Object[] right) {
        if (!(left instanceof Disk[] a) || !(right instanceof Disk[] b)) return Arrays.equals(left, right);
        if (a.length != b.length) return false;
        for (int i = 0; i < a.length; i++) {
            Disk x = a[i];
            Disk y = b[i];
            if (x == y) continue;
            if (x == null || y == null || x.item() != y.item() || stannum$appearance(x) != stannum$appearance(y)) return false;
        }
        return true;
    }

    @Redirect(method = "hashCode", at = @At(value = "INVOKE",
            target = "Ljava/util/Arrays;hashCode([Ljava/lang/Object;)I"))
    private int stannum$hashSlots(Object[] slots) {
        if (!(slots instanceof Disk[] disks)) return Arrays.hashCode(slots);
        int hash = 1;
        for (Disk disk : disks) {
            int bits = disk == null ? 0 : System.identityHashCode(disk.item()) * 31 + stannum$appearance(disk);
            hash = hash * 31 + bits;
        }
        return hash;
    }
}
