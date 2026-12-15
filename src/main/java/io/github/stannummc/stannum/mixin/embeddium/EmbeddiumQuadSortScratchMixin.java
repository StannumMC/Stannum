package io.github.stannummc.stannum.mixin.embeddium;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "me.jellysquid.mods.sodium.client.util.sorting.MergeSort", remap = false)
abstract class EmbeddiumQuadSortScratchMixin {}
