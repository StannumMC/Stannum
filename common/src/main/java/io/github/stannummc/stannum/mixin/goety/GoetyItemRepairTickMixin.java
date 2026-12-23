package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.utils.ItemHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ItemHelper.class, remap = false)
public abstract class GoetyItemRepairTickMixin {

    @Inject(
            method = "repairTick(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/Entity;Z)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void stannum$gateRepairTickBeforeInventoryScan(
            ItemStack stack,
            Entity entityIn,
            boolean isSelected,
            CallbackInfo ci
    ) {
        if (!(entityIn instanceof Player player) || (player.f_19797_ % 20) != 0 || !stack.m_41768_()) {
            ci.cancel();
        }
    }
}
