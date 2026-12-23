package io.github.stannummc.stannum.mixin.eclipticseasons;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/**
 * Post-apply anchor (priority 1500) eliminating {@code Float.valueOf} boxing in
 * {@code BiomeClimateManager.getDefaultTemperature} and {@code agent$GetBaseTemperature} via
 * {@link io.github.stannummc.stannum.engine.worldgen.BiomeClimateBoxingPatcher#patchClimateManager}.
 */
@Pseudo
@Mixin(targets = "com.teamtea.eclipticseasons.common.core.biome.BiomeClimateManager", priority = 1500, remap = false)
abstract class BiomeClimateBoxingMixin {}
