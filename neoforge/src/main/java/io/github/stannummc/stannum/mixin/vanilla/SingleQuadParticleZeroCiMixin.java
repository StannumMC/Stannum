package io.github.stannummc.stannum.mixin.vanilla;

import net.minecraft.client.particle.SingleQuadParticle;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = SingleQuadParticle.class, priority = 1500, remap = false)
abstract class SingleQuadParticleZeroCiMixin {}
