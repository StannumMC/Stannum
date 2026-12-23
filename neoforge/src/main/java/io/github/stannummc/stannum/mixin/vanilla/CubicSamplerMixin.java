package io.github.stannummc.stannum.mixin.vanilla;

import io.github.stannummc.stannum.worldgen.FastCubicSampler;
import net.minecraft.util.CubicSampler;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = CubicSampler.class, remap = false)
abstract class CubicSamplerMixin {
    @Inject(
            method = "gaussianSampleVec3(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/util/CubicSampler$Vec3Fetcher;)Lnet/minecraft/world/phys/Vec3;",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void stannum$fastGaussianSampleVec3(
            Vec3 position,
            CubicSampler.Vec3Fetcher fetcher,
            CallbackInfoReturnable<Vec3> callback) {
        if (FastCubicSampler.ENABLED) {
            callback.setReturnValue(FastCubicSampler.sample(position, fetcher));
        }
    }
}
