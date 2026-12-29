package io.github.stannummc.stannum.mixin.soulsweapons;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "net.soulsweaponry.util.WeaponUtil", priority = 500, remap = false)
abstract class WeaponModLookupMixin {}
