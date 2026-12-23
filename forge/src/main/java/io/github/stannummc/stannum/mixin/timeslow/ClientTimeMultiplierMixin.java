package io.github.stannummc.stannum.mixin.timeslow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = "net.wzz.time_slow.event.ClientTimeInterpolator", remap = false)
abstract class ClientTimeMultiplierMixin {
    @Unique private static final Float STANNUM_DEFAULT_MULTIPLIER = 1.0f;

    @Redirect(
            method = {"getTimeMultiplier", "getInterpolatedDayTime"},
            at = @At(value = "INVOKE", target = "Ljava/lang/Float;valueOf(F)Ljava/lang/Float;"),
            require = 0)
    private static Float stannum$reuseDefaultMultiplier(float multiplier) {
        return multiplier == 1.0f ? STANNUM_DEFAULT_MULTIPLIER : Float.valueOf(multiplier);
    }
}
