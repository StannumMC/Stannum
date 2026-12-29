package io.github.stannummc.stannum.mixin.mugging;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "net.gamesandsuch.muggingvillagersmod.procedures.RaycastMugProcedure", priority = 500, remap = false)
abstract class MuggingWeaponTagsMixin {}
