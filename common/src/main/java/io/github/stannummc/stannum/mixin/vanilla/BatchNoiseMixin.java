package io.github.stannummc.stannum.mixin.vanilla;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = {
        "net.minecraft.world.level.levelgen.synth.BlendedNoise",
        "net.minecraft.world.level.levelgen.DensityFunctions$Noise",
        "net.minecraft.world.level.levelgen.DensityFunctions$ShiftedNoise",
        "net.minecraft.world.level.levelgen.DensityFunctions$ShiftA",
        "net.minecraft.world.level.levelgen.DensityFunctions$ShiftB",
        "net.minecraft.world.level.levelgen.DensityFunctions$Shift",
        "net.minecraft.world.level.levelgen.DensityFunctions$WeirdScaledSampler",
        "net.minecraft.world.level.levelgen.DensityFunctions$Ap2",
        "net.minecraft.world.level.levelgen.DensityFunctions$RangeChoice",
        "net.minecraft.world.level.levelgen.DensityFunctions$Spline",
        "net.minecraft.world.level.levelgen.NoiseChunk$FlatCache",
        "net.minecraft.world.level.levelgen.NoiseChunk$Cache2D",
        "net.minecraft.world.level.levelgen.NoiseChunk$CacheOnce",
        "net.minecraft.world.level.levelgen.NoiseChunk$CacheAllInCell"
}, priority = 1500, remap = false)
abstract class BatchNoiseMixin {}
