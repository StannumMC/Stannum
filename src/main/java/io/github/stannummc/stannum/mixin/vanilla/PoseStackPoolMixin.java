package io.github.stannummc.stannum.mixin.vanilla;

import com.mojang.blaze3d.vertex.PoseStack;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Post-apply anchor (priority 1500, running after Embeddium's priority-900 {@code MatrixStackMixin})
 * enabling bounded per-{@link PoseStack} {@code Pose} pooling (max 64) via
 * {@link io.github.stannummc.stannum.engine.render.PoseStackPoolPatcher#patch}.
 */
@Mixin(value = PoseStack.class, priority = 1500, remap = false)
abstract class PoseStackPoolMixin {}
