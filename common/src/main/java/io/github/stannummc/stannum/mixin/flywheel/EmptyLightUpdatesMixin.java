package io.github.stannummc.stannum.mixin.flywheel;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "dev.engine_room.flywheel.backend.engine.LightStorage", remap = false)
abstract class EmptyLightUpdatesMixin {}
