package io.github.stannummc.stannum.mixin.citadel;

import com.github.alexthe666.citadel.client.model.TabulaModelRenderUtils;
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
@Mixin(targets = {"com.github.alexthe666.citadel.client.model.TabulaModelRenderUtils$ModelBox",
        "com.github.alexthe666.citadel.client.model.basic.BasicModelPart$ModelBox"}, remap = false)
abstract class CitadelModelBoxMixin implements PackedCitadelGeometry.Holder {
    @Shadow(remap = false) @Final public float posX1;
    @Shadow(remap = false) @Final public float posY1;
    @Shadow(remap = false) @Final public float posZ1;

    @Unique private float[] stannum$geometry;

    @Inject(method = "<init>(IIFFFFFFFFFZFF)V", at = @At("RETURN"))
    private void stannum$packBox(int texOffX, int texOffY,
                                 float x, float y, float z,
                                 float width, float height, float depth,
                                 float deltaX, float deltaY, float deltaZ,
                                 boolean mirror, float texWidth, float texHeight,
                                 CallbackInfo callback) {
        // The constructor rewrites x/y/z for inflation and swaps x for mirrored boxes.
        stannum$geometry = PackedCitadelGeometry.pack(
                texOffX, texOffY, this.posX1, this.posY1, this.posZ1, width, height, depth,
                deltaX, deltaY, deltaZ, mirror, texWidth, texHeight);
    }

    @Override
    public float[] stannum$packedGeometry() {
        return stannum$geometry;
    }
}
