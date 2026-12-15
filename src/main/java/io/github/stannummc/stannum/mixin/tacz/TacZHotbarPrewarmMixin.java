package io.github.stannummc.stannum.mixin.tacz;

import com.tacz.guns.client.event.TickAnimationEvent;
import io.github.stannummc.stannum.compat.tacz.TacZGunRenderCache;
import net.minecraftforge.event.TickEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(value = TickAnimationEvent.class, remap = false)
abstract class TacZHotbarPrewarmMixin {
    @Inject(method = "tickAnimation(Lnet/minecraftforge/event/TickEvent$ClientTickEvent;)V", at = @At("TAIL"))
    private static void stannum$prewarmHotbarGuns(TickEvent.ClientTickEvent event, CallbackInfo ci) {
        if (event.phase == TickEvent.Phase.END) {
            TacZGunRenderCache.tickPrewarm();
        }
    }
}
