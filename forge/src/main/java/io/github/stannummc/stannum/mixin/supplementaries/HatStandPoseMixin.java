package io.github.stannummc.stannum.mixin.supplementaries;

import com.mojang.blaze3d.vertex.PoseStack;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = PoseStack.class, priority = 500, remap = false)
abstract class HatStandPoseMixin {}
