package io.github.stannummc.stannum.mixin.citadel;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.github.alexthe666.citadel.server.entity.pathfinding.raycoms.pathjobs.AbstractPathJob", priority = 500, remap = false)
abstract class CitadelVisitedNodesMixin {}
