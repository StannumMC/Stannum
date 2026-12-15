package io.github.stannummc.stannum.mixin.vanilla;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "net.minecraft.world.level.lighting.SkyLightSectionStorage", remap = false)
abstract class SkyLightSnapshotMixin {}
