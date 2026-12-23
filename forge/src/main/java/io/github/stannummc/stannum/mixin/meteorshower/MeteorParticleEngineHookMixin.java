package io.github.stannummc.stannum.mixin.meteorshower;

import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Marker Mixin applying at priority 2000 so {@code MeteorParticleTrailPatcher} runs in
 * {@code postApply} after {@code meteor_shower}'s {@code ParticleEngineMixin} has been merged.
 */
@Mixin(value = ParticleEngine.class, priority = 2000, remap = false)
abstract class MeteorParticleEngineHookMixin {
}
