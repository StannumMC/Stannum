package io.github.stannummc.stannum.mixin.bettercombat;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "net.bettercombat.logic.PlayerAttackHelper", remap = false)
abstract class UnconditionalComboMixin {}
