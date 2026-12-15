package io.github.stannummc.stannum.mixin.vanilla;

import com.mojang.blaze3d.systems.RenderSystem;
import io.github.stannummc.stannum.worldgen.BiomeCornerLookup;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = BiomeManager.class, remap = false)
abstract class BiomeCornerLookupMixin {
    @Unique private static final boolean STANNUM_CORNER_CACHE_ALL_THREADS =
            Boolean.parseBoolean(System.getProperty("stannum.biomeCornerCache", "true"));
    @Shadow @Final private BiomeManager.NoiseBiomeSource f_47862_;
    @Shadow @Final private long f_47863_;

    @Inject(method = "m_204214_", at = @At("HEAD"), cancellable = true)
    private void stannum$lookupCorner(BlockPos position, CallbackInfoReturnable<Holder<Biome>> callback) {
        if (STANNUM_CORNER_CACHE_ALL_THREADS || RenderSystem.isOnRenderThread()) {
            callback.setReturnValue(BiomeCornerLookup.getBiome(f_47862_, f_47863_, position));
        }
    }
}
