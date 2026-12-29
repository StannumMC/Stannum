package io.github.stannummc.stannum.mixin.endinglib;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "icyllis.modernui.mc.text.ModernTextRenderer", priority = 500, remap = false)
abstract class EndingTextEntriesMixin {}
