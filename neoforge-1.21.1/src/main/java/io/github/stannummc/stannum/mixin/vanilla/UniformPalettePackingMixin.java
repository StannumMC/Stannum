package io.github.stannummc.stannum.mixin.vanilla;

import io.github.stannummc.stannum.worldgen.ChunkPaletteRemap;
import io.github.stannummc.stannum.worldgen.UniformPalettePacking;
import net.minecraft.core.IdMap;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.IntUnaryOperator;

@Mixin(value = PalettedContainer.class, remap = false)
abstract class UniformPalettePackingMixin<T> {
    @Unique private static final boolean STANNUM_PALETTE_CACHE = Boolean.getBoolean("stannum.chunkPaletteCache");
    @Shadow @Final private PalettedContainer.Strategy strategy;

    @Inject(method = "swapPalette([ILjava/util/function/IntUnaryOperator;)V", at = @At("HEAD"), cancellable = true)
    private static void stannum$remapSectionIndices(int[] indices, IntUnaryOperator mapIndex, CallbackInfo callback) {
        // Both vanilla callers use a stable mapping for the duration of the pack or unpack call.
        if (STANNUM_PALETTE_CACHE && ChunkPaletteRemap.tryRemap(indices, mapIndex)) {
            callback.cancel();
        }
    }

    @Inject(method = "pack", at = @At("HEAD"), cancellable = true)
    @SuppressWarnings("unchecked")
    private void stannum$packUniformPalette(IdMap<T> registry, PalettedContainer.Strategy strategy,
                                                CallbackInfoReturnable<PalettedContainerRO.PackedData<T>> callback) {
        if (this.strategy != strategy) {
            return;
        }
        var packed = UniformPalettePacking.tryPack((PalettedContainer<T>) (Object) this, strategy);
        if (packed != null) {
            callback.setReturnValue(packed);
        }
    }
}
