package io.github.stannummc.stannum.mixin.vanilla;

import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;

/** Selects the post-apply checks on the live precipitation renderer. */
@Mixin(value = LevelRenderer.class, remap = false)
abstract class WeatherRendererMixin {}
