package io.github.stannummc.stannum.mixin.shouldersurfing;

import com.github.exopandora.shouldersurfing.client.event.handler.ComputePlayerAimStateEventHandlerImpl;
import io.github.stannummc.stannum.compat.ShoulderSurfingCompat;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Pseudo
@Mixin(value = ComputePlayerAimStateEventHandlerImpl.class, remap = false)
abstract class ShoulderSurfing5AimingMixin {
    @Inject(
            method = "isAdaptiveItemStack(Lnet/minecraft/world/item/ItemStack;Ljava/util/List;Ljava/util/List;)Z",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private static void stannum$fastAdaptiveItemStack(
            ItemStack itemStack,
            List<? extends String> items,
            List<? extends String> itemProperties,
            CallbackInfoReturnable<Boolean> cir
    ) {
        Boolean fast = ShoulderSurfingCompat.isAdaptiveItemStackOrNull(itemStack, items, itemProperties);
        if (fast != null) {
            cir.setReturnValue(fast);
        }
    }
}
