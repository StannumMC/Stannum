package io.github.stannummc.stannum.mixin.abelatedgift;

import org.spongepowered.asm.mixin.Mixin;

/**
 * Post-apply anchor for {@link io.github.stannummc.stannum.compat.BelatedGiftBladeContextPatcher},
 * targeting {@code a_belated_gift}'s {@code BladeRenderContext} without requiring compile-time stubs.
 */
@Mixin(targets = "cn.star.a_belated_gift.client.render.BladeRenderContext", remap = false)
abstract class BladeRenderContextMixin {}
