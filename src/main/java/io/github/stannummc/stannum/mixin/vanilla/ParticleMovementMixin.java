package io.github.stannummc.stannum.mixin.vanilla;

import net.minecraft.client.particle.Particle;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = Particle.class, remap = false)
abstract class ParticleMovementMixin {}
