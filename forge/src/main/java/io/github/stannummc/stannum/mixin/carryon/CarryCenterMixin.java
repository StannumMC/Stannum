package io.github.stannummc.stannum.mixin.carryon;

import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = BlockPos.class, priority = 500, remap = false)
abstract class CarryCenterMixin {}
