package io.github.stannummc.stannum.mixin.endinglib;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.mega.endinglib.api.client.text.TextColorUtils", priority = 500, remap = false)
abstract class EndingColorCharsMixin {}
