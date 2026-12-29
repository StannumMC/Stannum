package io.github.stannummc.stannum.mixin.eclipticseasons;

import net.minecraft.client.renderer.block.model.BakedQuad;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = BakedQuad.class, priority = 500, remap = false)
abstract class SnowQuadReadMixin {}
