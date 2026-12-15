package io.github.stannummc.stannum.mixin.explorerscompass;

import io.github.stannummc.stannum.client.CompassHudPass;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.chaosthedude.explorerscompass.client.ClientEventHandler", remap = false)
abstract class ExplorersCompassHudMixin {
    @Shadow public abstract void onRenderTick(RenderGuiOverlayEvent.Post event);

    @Unique private CompassHudPass stannum$hudPass;

    @Inject(method = "onRenderTick(Lnet/minecraftforge/client/event/RenderGuiOverlayEvent$Post;)V",
            at = @At("HEAD"), cancellable = true, require = 1)
    private void stannum$deferHud(RenderGuiOverlayEvent.Post event, CallbackInfo callback) {
        if (stannum$hudPass == null) {
            stannum$hudPass = new CompassHudPass(this::onRenderTick);
        }
        if (stannum$hudPass.defer(event)) {
            callback.cancel();
        }
    }
}
