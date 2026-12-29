package io.github.stannummc.stannum.mixin.botanypots;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "net.darkhax.botanypots.common.impl.data.display.renderer.SimpleDisplayStateRenderer", remap = false)
abstract class QuadColorMixin {}
