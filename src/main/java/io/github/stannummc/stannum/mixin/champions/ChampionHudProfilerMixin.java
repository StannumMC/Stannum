package io.github.stannummc.stannum.mixin.champions;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "top.theillusivec4.champions.client.util.MouseHelper", remap = false)
abstract class ChampionHudProfilerMixin {}
