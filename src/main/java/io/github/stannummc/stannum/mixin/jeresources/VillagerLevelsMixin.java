package io.github.stannummc.stannum.mixin.jeresources;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "jeresources.entry.AbstractVillagerEntry", remap = false)
abstract class VillagerLevelsMixin {}
