package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.events.SoulEnergyEvents;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Set;
import java.util.function.Predicate;

@Mixin(value = SoulEnergyEvents.class, remap = false)
public abstract class GoetyEventSoulEnergyMixin {

    @SuppressWarnings({"rawtypes", "unchecked"})
    @Redirect(
            method = "onPlayerTick(Lnet/neoforged/neoforge/event/tick/PlayerTickEvent$Post;)V",
            at = @At(value = "INVOKE", target = "Ljava/util/Set;removeIf(Ljava/util/function/Predicate;)Z")
    )
    private static boolean stannum$throttleGrudgeAndAllySweep(
            Set set,
            Predicate filter,
            PlayerTickEvent.Post event
    ) {
        if (set.isEmpty() || (event.getEntity().tickCount % 20) != 0) {
            return false;
        }
        return set.removeIf(filter);
    }
}
