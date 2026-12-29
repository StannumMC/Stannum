package io.github.stannummc.stannum.mixin.sodiumextra;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "me.flashyreese.mods.sodiumextra.client.FrameCounter$FrameSample", remap = false)
abstract class FrameSampleMixin {}
