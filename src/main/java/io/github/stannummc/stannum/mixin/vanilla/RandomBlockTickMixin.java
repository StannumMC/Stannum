package io.github.stannummc.stannum.mixin.vanilla;

import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = ServerLevel.class, priority = 900, remap = false)
abstract class RandomBlockTickMixin {}
