package io.github.stannummc.stannum.mixin.vanilla;

import io.github.stannummc.stannum.natives.NativePerlin;
import io.github.stannummc.stannum.worldgen.AdjacentNoisePermutation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.synth.ImprovedNoise;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ImprovedNoise.class, remap = false)
abstract class ImprovedNoisePermutationMixin implements NativePerlin.PermutationAccess {
    @Shadow @Final private byte[] f_75324_;
    @Unique private char[] stannum$permutationPairs;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void stannum$packNoisePermutation(RandomSource random, CallbackInfo callback) {
        stannum$permutationPairs = AdjacentNoisePermutation.pack(f_75324_);
    }

    @Override
    public char[] stannum$permutationPairs() {
        // The engine exposes the pairs only after checking the transformed noise sampler.
        return null;
    }

    @Redirect(method = "m_75327_(DDDDD)D", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/synth/ImprovedNoise;m_164317_(IIIDDDD)D"), require = 0)
    private double stannum$sampleAdjacentFaces(ImprovedNoise sampler, int x, int y, int z,
                                               double dx, double dy, double dz, double fadeYInput) {
        return AdjacentNoisePermutation.sample(stannum$permutationPairs, x, y, z, dx, dy, dz, fadeYInput);
    }
}
