package io.github.stannummc.stannum.mixin.sodiumextra;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.occlusion.OcclusionCuller", priority = 800, remap = false)
abstract class FogDirectionsMixin {}
