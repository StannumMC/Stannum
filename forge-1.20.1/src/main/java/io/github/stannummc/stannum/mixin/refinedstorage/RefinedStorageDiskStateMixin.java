package io.github.stannummc.stannum.mixin.refinedstorage;

import io.github.stannummc.stannum.compat.RefinedStorageCompatibility;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.client.model.data.ModelProperty;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Arrays;

@Pseudo
@Mixin(targets = "com.refinedmods.refinedstorage.blockentity.DiskDriveBlockEntity", remap = false)
abstract class RefinedStorageDiskStateMixin {
    @Redirect(method = "getModelData", at = @At(value = "INVOKE",
            target = "Lnet/minecraftforge/client/model/data/ModelData$Builder;with(Lnet/minecraftforge/client/model/data/ModelProperty;Ljava/lang/Object;)Lnet/minecraftforge/client/model/data/ModelData$Builder;"),
            require = 0)
    private ModelData.Builder stannum$snapshotDiskSlots(ModelData.Builder builder,
                                                        ModelProperty<Object> property, Object value) {
        if (RefinedStorageCompatibility.DISK_MODEL_1_X && value instanceof Object[] slots) {
            value = Arrays.copyOf(slots, slots.length);
        }
        return builder.with(property, value);
    }
}
