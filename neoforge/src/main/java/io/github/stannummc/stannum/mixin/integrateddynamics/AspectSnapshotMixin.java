package io.github.stannummc.stannum.mixin.integrateddynamics;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "org.cyclops.integrateddynamics.core.part.PartStateAspectVariablesHandler", remap = false)
abstract class AspectSnapshotMixin {}
