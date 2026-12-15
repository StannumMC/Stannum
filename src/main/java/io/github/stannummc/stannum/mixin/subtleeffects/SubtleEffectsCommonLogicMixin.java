package io.github.stannummc.stannum.mixin.subtleeffects;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/**
 * Post-apply anchor (priority 1500) rewriting {@code CommonMixinLogic.shouldRenderParticle}
 * via {@link io.github.stannummc.stannum.engine.render.SubtleEffectsPatcher#patchCommonMixinLogic}.
 */
@Pseudo
@Mixin(targets = "einstein.subtle_effects.util.CommonMixinLogic", priority = 1500, remap = false)
abstract class SubtleEffectsCommonLogicMixin {}
