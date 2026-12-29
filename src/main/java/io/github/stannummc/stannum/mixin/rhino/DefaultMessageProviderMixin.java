package io.github.stannummc.stannum.mixin.rhino;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "dev.latvian.mods.rhino.ScriptRuntime$DefaultMessageProvider", remap = false)
abstract class DefaultMessageProviderMixin {}
