package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.capabilities.soulenergy.ISoulEnergy;
import com.Polarice3.Goety.utils.SEHelper;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = SEHelper.class, remap = false)
public abstract class GoetyCapSEHelperMixin {

    @Inject(
            method = "setTicksInAir(Lnet/minecraft/world/entity/player/Player;I)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void stannum$throttleTicksInAirSync(Player player, int tick, CallbackInfo ci) {
        if (player == null) {
            return;
        }
        ci.cancel();
        ISoulEnergy cap = SEHelper.getCapability(player);
        int prev = cap.getTicksInAir();
        if (prev == tick) {
            return;
        }
        cap.setTicksInAir(tick);
        // Client only tests getTicksInAir(player) > 2 (double-jump) and > 0 (landing reset),
        // and SoulEnergyEvents already ticks locally on client. Only send SEUpdatePacket on boundary transitions.
        if ((prev == 0) != (tick == 0) || (prev > 2) != (tick > 2)) {
            SEHelper.sendSEUpdatePacket(player);
        }
    }
}
