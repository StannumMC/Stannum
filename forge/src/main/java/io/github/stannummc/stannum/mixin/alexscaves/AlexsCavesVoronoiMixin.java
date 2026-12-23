package io.github.stannummc.stannum.mixin.alexscaves;

import com.github.alexmodguy.alexscaves.server.misc.VoronoiGenerator;
import io.github.stannummc.stannum.compat.alexscaves.AlexsCavesVoronoiCompat;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(value = VoronoiGenerator.class, remap = false)
abstract class AlexsCavesVoronoiMixin implements AlexsCavesVoronoiCompat.GeneratorAccess {
    @Shadow @Final private static double[] RandVecs2D;
    @Shadow @Final private static double[] RandVecs3D;

    @Shadow private long seed;
    @Shadow private double offsetAmount;
    @Shadow private VoronoiGenerator.DistanceType distanceType;

    @Override
    public double stannum$offsetAmount() {
        return this.offsetAmount;
    }

    @Override
    public VoronoiGenerator.DistanceType stannum$distanceType() {
        return this.distanceType;
    }

    @Override
    public double[] stannum$randVecs2D() {
        return RandVecs2D;
    }

    @Inject(method = "get2(DD)Lcom/github/alexmodguy/alexscaves/server/misc/VoronoiGenerator$VoronoiInfo;",
            at = @At("HEAD"), cancellable = true)
    private void stannum$fastGet2(double x, double z,
                                  CallbackInfoReturnable<VoronoiGenerator.VoronoiInfo> callback) {
        VoronoiGenerator.DistanceType type = this.distanceType;
        if (type != null && RandVecs2D != null && RandVecs2D.length >= 512) {
            callback.setReturnValue(AlexsCavesVoronoiCompat.get2(
                    this.seed, this.offsetAmount, type, RandVecs2D, x, z));
        }
    }

    @Inject(method = "get3(DDD)Lcom/github/alexmodguy/alexscaves/server/misc/VoronoiGenerator$VoronoiInfo;",
            at = @At("HEAD"), cancellable = true)
    private void stannum$fastGet3(double x, double y, double z,
                                  CallbackInfoReturnable<VoronoiGenerator.VoronoiInfo> callback) {
        VoronoiGenerator.DistanceType type = this.distanceType;
        if (type != null && RandVecs3D != null && RandVecs3D.length >= 1024) {
            callback.setReturnValue(AlexsCavesVoronoiCompat.get3(
                    this.seed, this.offsetAmount, type, RandVecs3D, x, y, z));
        }
    }
}
