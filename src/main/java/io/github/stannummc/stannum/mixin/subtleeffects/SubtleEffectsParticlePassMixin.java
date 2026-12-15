package io.github.stannummc.stannum.mixin.subtleeffects;

import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Anchor mixin for {@link io.github.stannummc.stannum.engine.render.SubtleEffectsPatcher#patchParticleEnginePass},
 * hoisting the active SubtleEffects culling {@code Frustum} / {@code FastFrustumPlanes} and {@code Camera}
 * position once per {@code ParticleEngine.render(..., Frustum)} pass with exception-safe cleanup.
 */
@Mixin(value = ParticleEngine.class, priority = 1500, remap = false)
public abstract class SubtleEffectsParticlePassMixin {
}
