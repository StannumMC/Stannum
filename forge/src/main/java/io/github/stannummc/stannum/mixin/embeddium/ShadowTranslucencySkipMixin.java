package io.github.stannummc.stannum.mixin.embeddium;

import io.github.stannummc.stannum.compat.oculus.OculusShadowState;
import me.jellysquid.mods.sodium.client.render.chunk.RenderSectionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Skips redundant Embeddium translucency sort-update scanning during Oculus/Mekalus shadow passes.
 * Shadow passes rebuild {@code shadowRenderLists} every frame while leaving main-pass {@code renderLists}
 * and {@code needsUpdate} intact; scanning main-pass {@code renderLists} for translucency sorting
 * inside shadow {@code createTerrainRenderList} wastes CPU and mutates section camera positions prematurely.
 */
@Mixin(value = RenderSectionManager.class, remap = false)
abstract class ShadowTranslucencySkipMixin {
    @Unique
    private static final boolean STANNUM_SKIP_SHADOW_TRANSLUCENCY =
            Boolean.parseBoolean(System.getProperty("stannum.skipShadowTranslucency", "true"));

    @Inject(method = "checkTranslucencyChange()V", at = @At("HEAD"), cancellable = true)
    private void stannum$skipShadowTranslucencyCheck(CallbackInfo callback) {
        if (STANNUM_SKIP_SHADOW_TRANSLUCENCY && OculusShadowState.isShadowPass()) {
            callback.cancel();
        }
    }
}
