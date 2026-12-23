package io.github.stannummc.stannum.mixin.superbwarfare;

import io.github.stannummc.stannum.compat.superbwarfare.GunWrapperCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.atsuishio.superbwarfare.data.CustomData", remap = false)
abstract class SuperbWarfareWrapperReloadMixin {
    @Inject(method = {"GUN_DATA$lambda$1", "GUN_RESOURCE$lambda$4"}, at = @At("RETURN"), require = 2)
    private static void stannum$invalidateWrappers(CallbackInfo ci) {
        GunWrapperCache.invalidate();
    }
}
