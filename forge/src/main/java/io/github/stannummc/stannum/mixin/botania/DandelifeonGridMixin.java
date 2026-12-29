package io.github.stannummc.stannum.mixin.botania;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "vazkii.botania.common.block.flower.generating.DandelifeonBlockEntity", priority = 500, remap = false)
abstract class DandelifeonGridMixin {}
