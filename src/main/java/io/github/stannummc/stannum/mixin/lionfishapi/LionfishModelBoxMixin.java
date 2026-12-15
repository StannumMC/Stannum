package io.github.stannummc.stannum.mixin.lionfishapi;

import com.github.L_Ender.lionfishapi.client.model.tools.LionfishModelRenderUtils;
import io.github.stannummc.stannum.compat.LionfishCompat;
import io.github.stannummc.stannum.resources.PackedCitadelGeometry;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(value = LionfishModelRenderUtils.ModelBox.class, remap = false)
abstract class LionfishModelBoxMixin implements PackedCitadelGeometry.Holder {
    @Shadow @Final public float posX1;
    @Shadow @Final public float posY1;
    @Shadow @Final public float posZ1;

    @Unique private float[] stannum$geometry;

    @Inject(method = "<init>(IIFFFFFFFFFZFF)V", at = @At("RETURN"))
    private void stannum$packBox(int texOffX, int texOffY,
                                 float x, float y, float z,
                                 float width, float height, float depth,
                                 float deltaX, float deltaY, float deltaZ,
                                 boolean mirror, float texWidth, float texHeight,
                                 CallbackInfo callback) {
        if (PackedCitadelGeometry.ENABLED && LionfishCompat.FAST_MODEL_ENABLED) {
            // The constructor rewrites x/y/z for inflation and swaps x for mirrored boxes.
            stannum$geometry = PackedCitadelGeometry.pack(
                    texOffX, texOffY, this.posX1, this.posY1, this.posZ1, width, height, depth,
                    deltaX, deltaY, deltaZ, mirror, texWidth, texHeight);
        }
    }

    @Override
    public float[] stannum$packedGeometry() {
        return stannum$geometry;
    }
}
