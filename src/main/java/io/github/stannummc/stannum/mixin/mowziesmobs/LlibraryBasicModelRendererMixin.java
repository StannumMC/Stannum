package io.github.stannummc.stannum.mixin.mowziesmobs;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.ilexiconn.llibrary.client.model.tools.BasicModelRenderer", remap = false)
abstract class LlibraryBasicModelRendererMixin {}
