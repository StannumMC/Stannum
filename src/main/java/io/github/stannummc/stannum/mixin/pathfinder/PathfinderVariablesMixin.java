package io.github.stannummc.stannum.mixin.pathfinder;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "net.mcreator.pathfinder.procedures.PlacePathProcedure", remap = false)
abstract class PathfinderVariablesMixin {}
