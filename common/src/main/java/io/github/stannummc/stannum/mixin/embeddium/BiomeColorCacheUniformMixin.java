package io.github.stannummc.stannum.mixin.embeddium;

import io.github.stannummc.stannum.compat.eclipticseasons.EclipticSeasonsCompat;
import io.github.stannummc.stannum.compat.OptimizationWarnings;
import io.github.stannummc.stannum.compat.UniformBiomeSliceAccess;
import io.github.stannummc.stannum.compat.eclipticseasons.EclipticSeasonsCompat;
import me.jellysquid.mods.sodium.client.world.biome.BiomeColorCache;
import me.jellysquid.mods.sodium.client.world.biome.BiomeSlice;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.core.Holder;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSpecialEffects;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = BiomeColorCache.class, remap = false)
abstract class BiomeColorCacheUniformMixin {
    @Shadow @Final private BiomeSlice biomeData;
    @Shadow private long populateStamp;
    @Shadow private int minX;
    @Shadow private int minZ;

    @Unique private static volatile ColorResolver stannum$vanillaGrass;
    @Unique private static volatile ColorResolver stannum$vanillaFoliage;
    @Unique private static volatile ColorResolver stannum$vanillaWater;
    @Unique private static volatile boolean stannum$uniformDisabled;

    @Unique private long stannum$grassStamp;
    @Unique private int stannum$grassColor;
    @Unique private long stannum$foliageStamp;
    @Unique private int stannum$foliageColor;
    @Unique private long stannum$waterStamp;
    @Unique private int stannum$waterColor;

    @Unique
    private static boolean stannum$isVanillaBiomeColorsLambda(ColorResolver resolver) {
        if (resolver == null) {
            return false;
        }
        if (resolver == stannum$vanillaGrass
                || resolver == stannum$vanillaFoliage
                || resolver == stannum$vanillaWater) {
            return true;
        }
        if (resolver.getClass().getName().startsWith("net.minecraft.client.renderer.BiomeColors$$Lambda")) {
            if (resolver == BiomeColors.f_108789_) {
                stannum$vanillaGrass = resolver;
            } else if (resolver == BiomeColors.f_108790_) {
                stannum$vanillaFoliage = resolver;
            } else if (resolver == BiomeColors.f_108791_) {
                stannum$vanillaWater = resolver;
            }
            return true;
        }
        return false;
    }

    @Unique
    private static boolean stannum$isPositionInvariantFoliage(ColorResolver resolver) {
        return stannum$isVanillaBiomeColorsLambda(resolver)
                || EclipticSeasonsCompat.isPositionInvariantFoliageResolver(resolver);
    }

    @Unique
    private static boolean stannum$isPositionInvariantGrass(ColorResolver resolver, Biome biome) {
        BiomeSpecialEffects effects = biome.m_47557_();
        if (effects == null || effects.m_47987_() != BiomeSpecialEffects.GrassColorModifier.NONE) {
            return false;
        }
        return stannum$isVanillaBiomeColorsLambda(resolver)
                || EclipticSeasonsCompat.isPositionInvariantGrassResolver(resolver);
    }

    @Unique
    private long stannum$tryFastUniformColor(ColorResolver resolver) {
        if (stannum$uniformDisabled) {
            return -1L;
        }
        try {
            if (!(this.biomeData instanceof UniformBiomeSliceAccess access)) {
                return -1L;
            }
            Holder<Biome> holder = access.stannum$getUniformBiome();
            if (holder == null) {
                return -1L;
            }
            long stamp = this.populateStamp;
            if (resolver == BiomeColors.f_108790_) {
                if (this.stannum$foliageStamp == stamp) {
                    return Integer.toUnsignedLong(this.stannum$foliageColor);
                }
                Biome biome = holder.m_203334_();
                if (biome != null && stannum$isPositionInvariantFoliage(resolver)) {
                    int color = resolver.m_130045_(biome, this.minX, this.minZ);
                    this.stannum$foliageColor = color;
                    this.stannum$foliageStamp = stamp;
                    return Integer.toUnsignedLong(color);
                }
                return -1L;
            }
            if (resolver == BiomeColors.f_108789_) {
                if (this.stannum$grassStamp == stamp) {
                    return Integer.toUnsignedLong(this.stannum$grassColor);
                }
                Biome biome = holder.m_203334_();
                if (biome != null && stannum$isPositionInvariantGrass(resolver, biome)) {
                    int color = resolver.m_130045_(biome, this.minX, this.minZ);
                    this.stannum$grassColor = color;
                    this.stannum$grassStamp = stamp;
                    return Integer.toUnsignedLong(color);
                }
                return -1L;
            }
            if (resolver == BiomeColors.f_108791_) {
                if (this.stannum$waterStamp == stamp) {
                    return Integer.toUnsignedLong(this.stannum$waterColor);
                }
                Biome biome = holder.m_203334_();
                if (biome != null && stannum$isVanillaBiomeColorsLambda(resolver)) {
                    int color = resolver.m_130045_(biome, this.minX, this.minZ);
                    this.stannum$waterColor = color;
                    this.stannum$waterStamp = stamp;
                    return Integer.toUnsignedLong(color);
                }
            }
            return -1L;
        } catch (Throwable failure) {
            stannum$uniformDisabled = true;
            OptimizationWarnings.fallback("BiomeColorCacheUniformMixin", "BiomeColorCache.getColor", failure);
            return -1L;
        }
    }

    @Inject(method = "getColor(Lnet/minecraft/world/level/ColorResolver;III)I", at = @At("HEAD"), cancellable = true)
    private void stannum$fastUniformColor(ColorResolver resolver, int wordX, int wordY, int wordZ,
                                          CallbackInfoReturnable<Integer> callback) {
        long packed = this.stannum$tryFastUniformColor(resolver);
        if (packed >= 0L) {
            callback.setReturnValue((int) packed);
        }
    }
}
