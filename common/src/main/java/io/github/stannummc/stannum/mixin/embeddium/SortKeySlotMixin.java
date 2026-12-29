package io.github.stannummc.stannum.mixin.embeddium;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "me.jellysquid.mods.sodium.client.util.sorting.VertexSorters$AbstractVertexSorter", remap = false)
abstract class SortKeySlotMixin {}
