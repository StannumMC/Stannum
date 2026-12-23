package io.github.stannummc.stannum.mixin.alexscaves;

import com.github.alexmodguy.alexscaves.AlexsCaves;
import com.github.alexmodguy.alexscaves.server.level.biome.ACBiomeRarity;
import com.github.alexmodguy.alexscaves.server.misc.VoronoiGenerator;
import io.github.stannummc.stannum.compat.alexscaves.AlexsCavesVoronoiCompat;
import net.minecraft.world.level.levelgen.synth.PerlinSimplexNoise;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(value = ACBiomeRarity.class, remap = false)
abstract class AlexsCavesBiomeRarityMixin {
    @Shadow @Final private static PerlinSimplexNoise NOISE_X;
    @Shadow @Final private static PerlinSimplexNoise NOISE_Z;
    @Shadow @Final private static VoronoiGenerator VORONOI_GENERATOR;
    @Shadow private static double biomeSize;
    @Shadow private static double seperationDistance;

    @Inject(method = "getRareBiomeInfoForQuad(JII)Lcom/github/alexmodguy/alexscaves/server/misc/VoronoiGenerator$VoronoiInfo;",
            at = @At("HEAD"), cancellable = true)
    private static void stannum$cacheRareBiomeColumn(
            long seed,
            int x,
            int z,
            CallbackInfoReturnable<VoronoiGenerator.VoronoiInfo> callback
    ) {
        if (!(VORONOI_GENERATOR instanceof AlexsCavesVoronoiCompat.GeneratorAccess)
                || AlexsCaves.COMMON_CONFIG == null
                || AlexsCaves.COMMON_CONFIG.caveBiomeWidthRandomness == null
                || NOISE_X == null
                || NOISE_Z == null) {
            return;
        }
        double widthRandomness = AlexsCaves.COMMON_CONFIG.caveBiomeWidthRandomness.get();
        callback.setReturnValue(AlexsCavesVoronoiCompat.getRareBiomeInfoCached(
                seed,
                x,
                z,
                seperationDistance,
                biomeSize,
                widthRandomness,
                NOISE_X,
                NOISE_Z,
                VORONOI_GENERATOR
        ));
    }
}
