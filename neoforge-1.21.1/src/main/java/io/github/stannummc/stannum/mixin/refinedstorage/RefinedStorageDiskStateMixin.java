package io.github.stannummc.stannum.mixin.refinedstorage;

import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Arrays;

@Pseudo
@Mixin(targets = "com.refinedmods.refinedstorage.neoforge.storage.diskdrive.ForgeDiskDriveBlockEntity", remap = false)
abstract class RefinedStorageDiskStateMixin {
    @Redirect(method = "getModelData", at = @At(value = "INVOKE",
            target = "Lnet/neoforged/neoforge/client/model/data/ModelData$Builder;with(Lnet/neoforged/neoforge/client/model/data/ModelProperty;Ljava/lang/Object;)Lnet/neoforged/neoforge/client/model/data/ModelData$Builder;"),
            require = 0)
    private ModelData.Builder stannum$snapshotDiskSlots(ModelData.Builder builder,
                                                        ModelProperty<Object> property, Object value) {
        if (value instanceof Object[] slots) {
            value = Arrays.copyOf(slots, slots.length);
        }
        return builder.with(property, value);
    }
}
