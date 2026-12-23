package io.github.stannummc.stannum.mixin.flib;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.component.CustomData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = "com.lothrazar.library.cap.item.EnergyCapabilityItemStack", remap = false)
abstract class ItemCapabilityInitMixin {
    // getEnergyStored only reads one integer. Keep the copy in setEnergyStored.
    @Redirect(method = "getEnergyStored", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/component/CustomData;copyTag()Lnet/minecraft/nbt/CompoundTag;"))
    private CompoundTag stannum$readEnergy(CustomData data) {
        return data.getUnsafe();
    }
}
