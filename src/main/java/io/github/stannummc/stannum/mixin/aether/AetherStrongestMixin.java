package io.github.stannummc.stannum.mixin.aether;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.aetherteam.aether.entity.ai.goal.MostDamageTargetGoal", priority = 500, remap = false)
abstract class AetherStrongestMixin {}
