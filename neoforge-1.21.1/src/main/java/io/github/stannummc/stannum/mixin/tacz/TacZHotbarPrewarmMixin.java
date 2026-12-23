package io.github.stannummc.stannum.mixin.tacz;

import com.tacz.guns.client.event.TickAnimationEvent;
import io.github.stannummc.stannum.compat.tacz.TacZGunRenderCache;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(value = TickAnimationEvent.class, remap = false)
abstract class TacZHotbarPrewarmMixin {
    @Inject(method = "tickAnimation(Lnet/neoforged/neoforge/client/event/ClientTickEvent$Pre;)V", at = @At("TAIL"))
    private static void stannum$prewarmHotbarGuns(ClientTickEvent.Pre event, CallbackInfo ci) {
        TacZGunRenderCache.tickPrewarm();
    }
}
