package io.github.stannummc.stannum.mixin.entityculling;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "dev.tr7zw.entityculling.versionless.occlusionculling.OcclusionCullingInstance", remap = false)
abstract class VoxelPointsMixin {}
