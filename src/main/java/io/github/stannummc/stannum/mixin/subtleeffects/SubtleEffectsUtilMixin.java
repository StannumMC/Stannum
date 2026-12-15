package io.github.stannummc.stannum.mixin.subtleeffects;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/**
 * Post-apply anchor (priority 1500) rewriting {@code Util.isBCWPPackLoaded}
 * via {@link io.github.stannummc.stannum.engine.render.SubtleEffectsPatcher#patchUtil}.
 */
@Pseudo
@Mixin(targets = "einstein.subtle_effects.util.Util", priority = 1500, remap = false)
abstract class SubtleEffectsUtilMixin {}
