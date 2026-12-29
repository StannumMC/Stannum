package io.github.stannummc.stannum.mixin.bettercombat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "net.bettercombat.client.collision.OrientedBoundingBox", priority = 600, remap = false)
abstract class BetterCombatProjectionMixin {}
