package io.github.stannummc.stannum.mixin.vanilla;

import com.mojang.blaze3d.vertex.VertexSorting;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = VertexSorting.class, remap = false)
interface NumericVertexSortingMixin {}
