package io.github.stannummc.stannum.mixin.meteorshower;

import io.github.stannummc.stannum.compat.MeteorShowerTrailCompat;
import net.exmo.meteor_shower.config.TrailConfigManager;
import net.exmo.meteor_shower.config.data.TrailConfigData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(value = TrailConfigManager.class, remap = false)
abstract class MeteorTrailConfigManagerMixin {
    @Inject(method = {"loadConfigs()V", "loadDefaultConfigs()V"}, at = @At("TAIL"))
    private static void stannum$invalidateAfterLoad(CallbackInfo callback) {
        MeteorShowerTrailCompat.invalidateTrailConfigCache();
    }

    @Inject(method = "setEntityTrail(Ljava/lang/String;Lnet/exmo/meteor_shower/config/data/TrailConfigData;)V",
            at = @At("TAIL"))
    private static void stannum$invalidateAfterSet(String id, TrailConfigData data, CallbackInfo callback) {
        MeteorShowerTrailCompat.invalidateTrailConfigCache();
    }
}
