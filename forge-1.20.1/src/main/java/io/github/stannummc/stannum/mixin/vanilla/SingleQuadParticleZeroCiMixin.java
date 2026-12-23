package io.github.stannummc.stannum.mixin.vanilla;

import net.minecraft.client.particle.SingleQuadParticle;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Post-apply anchor (priority 1500, running after Flerovium priority 100 and Embeddium priority 1000)
 * stripping {@code CallbackInfo} allocations from {@code SingleQuadParticle.m_5744_} HEAD fast-render
 * injections via {@link io.github.stannummc.stannum.engine.render.SubtleEffectsPatcher#patchSingleQuadParticle}.
 */
@Mixin(value = SingleQuadParticle.class, priority = 1500, remap = false)
abstract class SingleQuadParticleZeroCiMixin {}
