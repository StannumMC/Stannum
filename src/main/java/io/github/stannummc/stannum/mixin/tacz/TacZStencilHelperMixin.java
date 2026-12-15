package io.github.stannummc.stannum.mixin.tacz;

import com.tacz.guns.util.RenderHelper;
import io.github.stannummc.stannum.compat.tacz.TacZGunRenderCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(value = RenderHelper.class, remap = false)
abstract class TacZStencilHelperMixin {
    @Inject(method = "enableItemEntityStencilTest()V", at = @At("HEAD"))
    private static void stannum$onEnableStencil(CallbackInfo ci) {
        TacZGunRenderCache.markStencilActive();
    }
}
