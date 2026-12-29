package io.github.stannummc.stannum.mixin.botania;

import net.minecraft.world.entity.decoration.ItemFrame;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = ItemFrame.class, priority = 500, remap = false)
abstract class FrameConstructorMixin {}
