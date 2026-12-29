package io.github.stannummc.stannum.mixin.slashblade;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "mods.flammpfeil.slashblade.client.renderer.gui.RankRenderer", priority = 500, remap = false)
abstract class BelatedRankCallbackMixin {}
