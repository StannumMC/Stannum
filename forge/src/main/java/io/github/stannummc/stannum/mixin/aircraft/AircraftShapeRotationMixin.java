package io.github.stannummc.stannum.mixin.aircraft;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "immersive_aircraft.entity.VehicleEntity", priority = 500, remap = false)
abstract class AircraftShapeRotationMixin {}
