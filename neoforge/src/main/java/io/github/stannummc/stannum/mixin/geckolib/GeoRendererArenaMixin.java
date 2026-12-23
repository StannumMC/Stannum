package io.github.stannummc.stannum.mixin.geckolib;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.stannummc.stannum.compat.GeoBoneBatch;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;

@Pseudo
@Mixin(value = GeoRenderer.class, remap = false)
interface GeoRendererArenaMixin {
    @Inject(method = "renderCubesOfBone", at = @At("HEAD"), cancellable = true)
    private void stannum$render(PoseStack poses, GeoBone bone, VertexConsumer consumer,
                                int light, int overlay, int color, CallbackInfo callback) {
        if (bone instanceof GeoBoneBatch batch && GeoBoneBatch.STANDARD.get(getClass())
                && batch.stannum$draw(poses, consumer, light, overlay, color)) callback.cancel();
    }
}
