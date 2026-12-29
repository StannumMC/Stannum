package io.github.stannummc.stannum.mixin.alexsmobs;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.ai.EndergradeAITargetItems$Sorter", priority = 500, remap = false)
abstract class EndergradeDropSorterMixin {}
