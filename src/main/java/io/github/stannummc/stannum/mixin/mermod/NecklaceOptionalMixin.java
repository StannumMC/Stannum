package io.github.stannummc.stannum.mixin.mermod;

import net.minecraftforge.common.util.LazyOptional;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = LazyOptional.class, priority = 500, remap = false)
abstract class NecklaceOptionalMixin {}
