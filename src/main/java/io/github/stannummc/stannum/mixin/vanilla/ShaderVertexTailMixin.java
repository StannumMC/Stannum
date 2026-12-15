package io.github.stannummc.stannum.mixin.vanilla;

import com.mojang.blaze3d.vertex.BufferBuilder;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = BufferBuilder.class, priority = 500, remap = false)
abstract class ShaderVertexTailMixin {}
