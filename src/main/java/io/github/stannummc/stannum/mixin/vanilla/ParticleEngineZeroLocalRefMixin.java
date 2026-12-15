package io.github.stannummc.stannum.mixin.vanilla;

import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Anchor mixin for {@link io.github.stannummc.stannum.engine.render.ParticleEngineLocalRefPatcher}.
 * Runs at priority 1500 (strictly after Flerovium's priority-500 {@code ParticleEngineMixin}
 * and SubtleEffects' {@code ForgeParticleEngineMixin}).
 */
@Mixin(value = ParticleEngine.class, priority = 1500, remap = false)
public abstract class ParticleEngineZeroLocalRefMixin {}
