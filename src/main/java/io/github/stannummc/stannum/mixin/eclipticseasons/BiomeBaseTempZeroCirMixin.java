package io.github.stannummc.stannum.mixin.eclipticseasons;

import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Post-apply anchor (priority 1500, running after Ecliptic Seasons' {@code MixinBiome})
 * eliminating {@code CallbackInfoReturnable} + {@code Float} boxing in {@code Biome.m_47554_()}
 * via {@link io.github.stannummc.stannum.engine.worldgen.BiomeClimateBoxingPatcher#patchBiomeBaseTemp}.
 */
@Mixin(value = Biome.class, priority = 1500, remap = false)
abstract class BiomeBaseTempZeroCirMixin {}
