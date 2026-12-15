package io.github.stannummc.stannum.mixin.vanilla;

import io.github.stannummc.stannum.worldgen.NoiseChunkWrapHelper;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

@Mixin(value = NoiseChunk.class, remap = false)
public abstract class NoiseChunkWrapMixin implements NoiseChunkWrapHelper.FastWrapAccess {
    @Shadow @Final @Mutable private Map<DensityFunction, DensityFunction> f_209161_;
    @Shadow private DensityFunction m_209233_(DensityFunction unwrapped) { throw new AssertionError(); }

    @Inject(method = "<init>", at = @At("RETURN"), require = 0)
    private void stannum$useFastWrappedMap(CallbackInfo callback) {
        if (this.f_209161_ != null && !(this.f_209161_ instanceof Object2ObjectOpenHashMap)) {
            this.f_209161_ = new Object2ObjectOpenHashMap<>(this.f_209161_);
        }
    }

    @Override
    public DensityFunction stannum$wrapFast(DensityFunction unwrapped) {
        Map<DensityFunction, DensityFunction> wrapped = this.f_209161_;
        DensityFunction existing = wrapped.get(unwrapped);
        if (existing == null) {
            existing = this.m_209233_(unwrapped);
            wrapped.put(unwrapped, existing);
        }
        return existing;
    }
}
