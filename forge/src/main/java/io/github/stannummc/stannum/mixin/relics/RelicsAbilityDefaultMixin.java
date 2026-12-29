package io.github.stannummc.stannum.mixin.relics;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "it.hurts.sskirillss.relics.system.casts.handlers.CacheHandler", priority = 500, remap = false)
abstract class RelicsAbilityDefaultMixin {}
