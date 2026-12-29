package io.github.stannummc.stannum.mixin.flywheel;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "dev.engine_room.flywheel.backend.engine.LightDataCollector", remap = false)
abstract class LightOcclusionMixin {}
