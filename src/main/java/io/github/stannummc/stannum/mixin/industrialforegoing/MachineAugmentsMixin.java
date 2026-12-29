package io.github.stannummc.stannum.mixin.industrialforegoing;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.hrznstudio.titanium.block.tile.MachineTile", remap = false)
abstract class MachineAugmentsMixin {}
