package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.events.SoulEnergyEvents;
import net.minecraftforge.event.TickEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Set;
import java.util.function.Predicate;

@Mixin(value = SoulEnergyEvents.class, remap = false)
public abstract class GoetyEventSoulEnergyMixin {

    @SuppressWarnings({"rawtypes", "unchecked"})
    @Redirect(
            method = "onPlayerTick(Lnet/minecraftforge/event/TickEvent$PlayerTickEvent;)V",
            at = @At(value = "INVOKE", target = "Ljava/util/Set;removeIf(Ljava/util/function/Predicate;)Z")
    )
    private static boolean stannum$throttleGrudgeAndAllySweep(
            Set set,
            Predicate filter,
            TickEvent.PlayerTickEvent event
    ) {
        if (set.isEmpty() || event.phase != TickEvent.Phase.END || (event.player.f_19797_ % 20) != 0) {
            return false;
        }
        return set.removeIf(filter);
    }
}
