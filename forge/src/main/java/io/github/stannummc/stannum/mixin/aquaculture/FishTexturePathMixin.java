package io.github.stannummc.stannum.mixin.aquaculture;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.teammetallurgy.aquaculture.client.renderer.entity.AquaFishRenderer", priority = 500, remap = false)
abstract class FishTexturePathMixin {}
