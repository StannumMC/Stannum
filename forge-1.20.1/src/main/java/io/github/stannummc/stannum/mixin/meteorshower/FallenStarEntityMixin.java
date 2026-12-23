package io.github.stannummc.stannum.mixin.meteorshower;

import io.github.stannummc.stannum.compat.MeteorShowerTrailCompat;
import net.exmo.meteor_shower.content.entity.FallenStarEntity;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(value = FallenStarEntity.class, remap = false)
abstract class FallenStarEntityMixin {
    @Inject(method = "getViewerDistanceSq()D", at = @At("HEAD"), cancellable = true)
    private void stannum$cameraViewerDistanceSq(CallbackInfoReturnable<Double> callback) {
        double distSq = MeteorShowerTrailCompat.tryComputeCameraDistanceSq((Entity) (Object) this);
        if (distSq >= 0.0D) {
            callback.setReturnValue(distSq);
        }
    }
}
