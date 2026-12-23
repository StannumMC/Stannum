package io.github.stannummc.stannum.mixin.goetyrevelation;

import io.github.stannummc.stannum.compat.goety.addons.RevelationRenderTypeCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import z1gned.goetyrevelation.client.shader.core.NetherStarShaderInstance;

/**
 * Fixes switch fallthrough in {@link NetherStarShaderInstance#setCosmicIcon()} (reducing 55
 * redundant uniform uploads to 10, eliminating 10 {@code float[4]} allocations, and applying
 * the model-view matrix once instead of 10x).
 */
@Mixin(value = NetherStarShaderInstance.class, remap = false)
public abstract class GoetyRevelationCosmicShaderMixin {

    @Inject(method = "setCosmicIcon()V", at = @At("HEAD"), cancellable = true)
    private void stannum$uploadCosmicIconsWithoutFallthrough(CallbackInfo ci) {
        RevelationRenderTypeCache.uploadCosmicIconsFast((NetherStarShaderInstance) (Object) this);
        ci.cancel();
    }
}
