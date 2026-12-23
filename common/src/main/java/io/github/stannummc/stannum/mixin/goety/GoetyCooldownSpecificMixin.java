package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.capabilities.soulenergy.FocusCooldown;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

@Pseudo
@Mixin(value = FocusCooldown.class, remap = false)
public abstract class GoetyCooldownSpecificMixin {

    @Shadow
    @Final
    public Map<String, ?> cooldownsSpecific;

    @Inject(
            method = "isOnSpecificCooldown(Lnet/minecraft/world/item/ItemStack;)Z",
            at = @At("HEAD"),
            cancellable = true
    )
    private void stannum$fastEmptyIsOnSpecificCooldown(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        if (this.cooldownsSpecific.isEmpty()) {
            cir.setReturnValue(false);
        }
    }

    @Inject(
            method = "getSpecificCooldownPercent(Lnet/minecraft/world/item/ItemStack;)F",
            at = @At("HEAD"),
            cancellable = true
    )
    private void stannum$fastEmptyGetSpecificCooldownPercent(ItemStack stack, CallbackInfoReturnable<Float> cir) {
        if (this.cooldownsSpecific.isEmpty()) {
            cir.setReturnValue(0.0F);
        }
    }
}
