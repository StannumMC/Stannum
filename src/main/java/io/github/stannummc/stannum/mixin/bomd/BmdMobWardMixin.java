package io.github.stannummc.stannum.mixin.bomd;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.cerbon.bosses_of_mass_destruction.block.custom.MobWardBlock", remap = false)
abstract class BmdMobWardMixin {}
