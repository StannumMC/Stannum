package io.github.stannummc.stannum.mixin.revelationfix;

import com.Polarice3.Goety.client.render.model.ApostleModel;
import com.Polarice3.Goety.common.entities.boss.Apostle;
import com.mega.revelationfix.common.apollyon.client.ClientDeathPerformance;
import net.minecraftforge.client.event.RenderLivingEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fixes {@link ClientDeathPerformance#apollyonDeath} subscribing to the abstract
 * {@link RenderLivingEvent} superclass (which fired on both {@code Pre} and {@code Post} for every
 * living entity render, halving dispatch work and eliminating duplicate death VFX draws).
 */
@Pseudo
@Mixin(value = ClientDeathPerformance.class, remap = false)
public abstract class RevelationFixDeathRenderMixin {

    @Inject(
            method = "apollyonDeath(Lnet/minecraftforge/client/event/RenderLivingEvent;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private static void stannum$onlyRunOnPostRender(
            RenderLivingEvent<Apostle, ApostleModel<Apostle>> event, CallbackInfo ci) {
        if (!(event instanceof RenderLivingEvent.Post<?, ?>)) {
            ci.cancel();
        }
    }
}
