package io.github.stannummc.stannum.mixin.goetycataclysm;

import com.Polarice3.goety_cataclysm.common.events.GCEvents;
import net.minecraftforge.event.level.LevelEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Cancels {@link GCEvents#worldUnload(LevelEvent.Unload)} which discarded {@code ArrayUtils.remove}
 * return values while clearing {@code NEW_GOLEM_TYPES}, causing unbounded {@code GolemType} enum
 * growth across dimension unloads/reloads. Paired with {@link GoetyCataclysmGolemTypesMixin}.
 */
@Mixin(value = GCEvents.class, remap = false)
public abstract class GoetyCataclysmEventsUnloadMixin {

    @Inject(
            method = "worldUnload(Lnet/minecraftforge/event/level/LevelEvent$Unload;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void stannum$preserveRegisteredGolemTypesOnUnload(
            LevelEvent.Unload event, CallbackInfo ci) {
        ci.cancel();
    }
}
