package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.capabilities.soulenergy.ISoulEnergy;
import com.Polarice3.Goety.utils.SEHelper;
import io.github.stannummc.stannum.compat.goety.common.GoetyCommonCompat;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = SEHelper.class, remap = false)
public abstract class GoetyCapSEHelperMixin {

    @Inject(
            method = "getCapability(Lnet/minecraft/world/entity/player/Player;)Lcom/Polarice3/Goety/common/capabilities/soulenergy/ISoulEnergy;",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void stannum$lazySECapability(Player player, CallbackInfoReturnable<ISoulEnergy> cir) {
        cir.setReturnValue(GoetyCommonCompat.getSECapability(player));
    }

    @Inject(
            method = "isGrudged(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/entity/LivingEntity;)Z",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void stannum$fastIsGrudged(Player owner, LivingEntity livingEntity, CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(GoetyCommonCompat.isGrudgedFast(owner, livingEntity));
    }

    @Inject(
            method = "isAlly(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/entity/LivingEntity;)Z",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void stannum$fastIsAlly(Player owner, LivingEntity livingEntity, CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(GoetyCommonCompat.isAllyFast(owner, livingEntity));
    }

    @Inject(
            method = "isGrounded(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/entity/LivingEntity;)Z",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void stannum$fastIsGrounded(Player owner, LivingEntity livingEntity, CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(GoetyCommonCompat.isGroundedFast(owner, livingEntity));
    }

    @Inject(
            method = "setTicksInAir(Lnet/minecraft/world/entity/player/Player;I)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void stannum$throttleTicksInAirSync(Player player, int tick, CallbackInfo ci) {
        GoetyCommonCompat.setTicksInAirThrottled(player, tick);
        ci.cancel();
    }
}
