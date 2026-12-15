package io.github.stannummc.stannum.mixin.meteorshower;

import io.github.stannummc.stannum.compat.MeteorShowerTrailCompat;
import it.hurts.octostudios.octolib.event.LevelRenderEvents;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(value = LevelRenderEvents.class, remap = false)
abstract class OctoLevelRenderEventsMixin {
    @Inject(method = "onRenderLevelStage(Lnet/minecraftforge/client/event/RenderLevelStageEvent;)V",
            at = @At("HEAD"), cancellable = true)
    private static void stannum$fastRenderMeteorTrails(RenderLevelStageEvent event, CallbackInfo callback) {
        if (MeteorShowerTrailCompat.tryRenderLevelStage(event)) {
            callback.cancel();
        }
    }
}
