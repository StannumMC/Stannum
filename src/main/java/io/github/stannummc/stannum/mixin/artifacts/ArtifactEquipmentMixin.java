package io.github.stannummc.stannum.mixin.artifacts;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "artifacts.forge.platform.ForgePlatformHelper", priority = 500, remap = false)
abstract class ArtifactEquipmentMixin {}
