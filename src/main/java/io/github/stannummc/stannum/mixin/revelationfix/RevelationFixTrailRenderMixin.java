package io.github.stannummc.stannum.mixin.revelationfix;

import com.mega.revelationfix.common.event.handler.ClientEventHandler;
import io.github.stannummc.stannum.compat.goety.addons.RevelationFixCompat;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Eliminates idle per-frame {@code new PoseStack()} + {@code new Transformation(...)} SVD matrix
 * decomposition in {@code RevelationFix 4.0}'s {@link ClientEventHandler#drawTrails}, and copies
 * {@code Matrix4f}/{@code Matrix3f} directly when active trails are queued.
 */
@Pseudo
@Mixin(value = ClientEventHandler.class, remap = false)
public abstract class RevelationFixTrailRenderMixin {

    @Inject(
            method = "drawTrails(Lnet/minecraftforge/client/event/RenderLevelStageEvent;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private static void stannum$skipIdleSvdAndCopyPoseDirectly(
            RenderLevelStageEvent event, CallbackInfo ci) {
        if (RevelationFixCompat.handleRf40DrawTrails(event)) {
            ci.cancel();
        }
    }
}
