package io.github.stannummc.stannum.mixin.vanilla;

import io.github.stannummc.stannum.natives.NativePerlin;
import it.unimi.dsi.fastutil.doubles.DoubleList;
import net.minecraft.world.level.levelgen.synth.ImprovedNoise;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(value = PerlinNoise.class, remap = false, priority = 900)
abstract class NativePerlinNoiseMixin {
    @Shadow @Final private ImprovedNoise[] f_75390_;
    @Shadow @Final private DoubleList f_75391_;
    @Shadow @Final private double f_75392_;
    @Shadow @Final private double f_75393_;
    @Unique private NativePerlin stannum$nativePerlin;

    @Unique
    private void stannum$prepareNativeOctaves() {
        if (((Object) this).getClass() == PerlinNoise.class) {
            stannum$nativePerlin = NativePerlin.create(f_75390_, f_75391_, f_75393_, f_75392_);
        }
    }

    @Unique
    private void stannum$preparePlannedOctaves(ImprovedNoise[] octaves, double[] amplitudes, double[] frequencies,
                                               double[] factors) {
        if (((Object) this).getClass() == PerlinNoise.class) {
            stannum$nativePerlin = NativePerlin.createFromPlan(octaves, amplitudes, frequencies, factors);
        }
    }

    @Unique
    private double stannum$sampleNativeOctaves(double x, double y, double z, double scale, double limit, boolean origin) {
        NativePerlin nativePerlin = stannum$nativePerlin;
        return nativePerlin == null ? Double.NaN : nativePerlin.sample(f_75391_, x, y, z, scale, limit, origin);
    }
}
