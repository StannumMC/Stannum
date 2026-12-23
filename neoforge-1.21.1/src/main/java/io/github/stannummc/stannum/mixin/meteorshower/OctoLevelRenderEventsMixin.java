package io.github.stannummc.stannum.mixin.meteorshower;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.stannummc.stannum.compat.MeteorShowerTrailCompat;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "it.hurts.octostudios.octolib.event.LevelRenderEvents", remap = false)
abstract class OctoLevelRenderEventsMixin {
    @WrapMethod(method = "renderLevelRender")
    private static void stannum$renderTrails(RenderLevelStageEvent event, Operation<Void> original) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            original.call(event);
            return;
        }
        var previous = MeteorShowerTrailCompat.setView(event);
        try {
            original.call(event);
        } finally {
            MeteorShowerTrailCompat.setView(previous);
        }
    }
}
