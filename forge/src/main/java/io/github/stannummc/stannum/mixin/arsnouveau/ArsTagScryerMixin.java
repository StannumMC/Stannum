package io.github.stannummc.stannum.mixin.arsnouveau;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.hollingsworth.arsnouveau.api.scrying.CompoundScryer", priority = 500, remap = false)
abstract class ArsTagScryerMixin {}
