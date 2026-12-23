package io.github.stannummc.stannum.mixin.meteorshower;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.stannummc.stannum.compat.MeteorShowerTrailCompat;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;

@Pseudo
@Mixin(targets = "net.exmo.meteor_shower.content.provider.FallenStarEntityTrailProvider", remap = false)
abstract class FallenStarTrailMixin {
    @Shadow public abstract int getTrailFaces();
    @Shadow public abstract double getTrailScale();
    @Shadow public abstract double getTrailWidthPower();
    @Shadow private int cachedFadeInColor;
    @Shadow private int cachedFadeOutColor;
    @Unique private MeteorShowerTrailCompat stannum$trail;
    @Unique private boolean stannum$drawing;

    // The provider has already sampled and pruned its history. Keep its exact order and fade.
    @Inject(method = "renderTrail", at = @At(value = "INVOKE",
            target = "Lnet/exmo/meteor_shower/content/provider/FallenStarEntityTrailProvider;getTrailFaces()I"),
            cancellable = true)
    private void stannum$emit(float partialTick, PoseStack poses, MultiBufferSource source, CallbackInfo ci,
                               @Local(index = 5) Vec3 origin, @Local(index = 20) ArrayList<Vec3> points) {
        if (stannum$drawing || points.size() < 2) return;
        int sides = Math.max(2, getTrailFaces());
        if (sides > 256) return;
        if (stannum$trail == null || stannum$trail.sides() != sides) {
            stannum$trail = new MeteorShowerTrailCompat(sides);
        }
        double scale = getTrailScale();
        double power = Math.max(0.05, getTrailWidthPower());
        if (!stannum$trail.visible(points, origin, scale)) {
            ci.cancel();
            return;
        }
        poses.pushPose();
        stannum$drawing = true;
        try {
            stannum$trail.draw(points, origin, scale, power, cachedFadeInColor, cachedFadeOutColor,
                    poses.last().pose(), source.getBuffer(MeteorTrailRenderType.stannum$trail()));
        } finally {
            stannum$drawing = false;
            poses.popPose();
        }
        ci.cancel();
    }
}
