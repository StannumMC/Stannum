package io.github.stannummc.stannum.mixin.vanilla;

import io.github.stannummc.stannum.compat.BatchNoiseCompat;
import net.minecraft.world.level.levelgen.NoiseChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;

@Pseudo
@Mixin(targets = "net.minecraft.world.level.levelgen.NoiseChunk$1", remap = false)
abstract class BatchNoiseSliceProviderMixin implements BatchNoiseCompat.SliceProviderAccess {
    @Shadow(remap = false) @Final NoiseChunk f_209249_;

    @Override
    public NoiseChunk stannum$noiseChunk() {
        return f_209249_;
    }
}
