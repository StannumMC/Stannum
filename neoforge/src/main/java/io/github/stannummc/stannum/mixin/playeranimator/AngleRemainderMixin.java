package io.github.stannummc.stannum.mixin.playeranimator;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "dev.kosmx.playerAnim.core.util.MathHelper", remap = false)
abstract class AngleRemainderMixin {}
