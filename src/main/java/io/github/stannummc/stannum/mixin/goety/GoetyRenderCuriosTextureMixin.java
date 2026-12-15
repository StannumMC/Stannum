package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.client.render.CuriosRenderer;
import io.github.stannummc.stannum.compat.goety.render.GoetyModelCache;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = CuriosRenderer.class, remap = false)
public abstract class GoetyRenderCuriosTextureMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true, remap = false)
    private static void stannum$memoizeCuriosTexture(
            String textureName, CallbackInfoReturnable<ResourceLocation> cir) {
        if (GoetyModelCache.ENABLED) {
            cir.setReturnValue(GoetyModelCache.getCurioTexture(textureName));
        }
    }
}
