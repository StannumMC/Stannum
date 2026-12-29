package io.github.stannummc.stannum.mixin.flerovium;

import com.mojang.blaze3d.vertex.PoseStack.Pose;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = Pose.class, priority = 500, remap = false)
abstract class CuboidPoseMixin {}
