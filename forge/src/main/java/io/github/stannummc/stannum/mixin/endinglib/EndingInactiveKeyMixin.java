package io.github.stannummc.stannum.mixin.endinglib;

import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = KeyMapping.class, priority = 500, remap = false)
abstract class EndingInactiveKeyMixin {}
