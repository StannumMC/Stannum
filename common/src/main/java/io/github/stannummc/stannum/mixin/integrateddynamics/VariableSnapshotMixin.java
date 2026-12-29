package io.github.stannummc.stannum.mixin.integrateddynamics;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "org.cyclops.integrateddynamics.api.evaluate.expression.VariableAdapter", remap = false)
abstract class VariableSnapshotMixin {}
