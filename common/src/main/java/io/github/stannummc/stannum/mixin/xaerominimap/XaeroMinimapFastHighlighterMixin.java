package io.github.stannummc.stannum.mixin.xaerominimap;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/**
 * Late-priority (2000) postApply host eliminating {@code DimensionHighlighterHandler} iterator
 * allocations in Xaero's Minimap via
 * {@link io.github.stannummc.stannum.engine.XaeroFastMapPatcher#patchPostApply}.
 */
@Pseudo
@Mixin(targets = "xaero.common.minimap.highlight.DimensionHighlighterHandler", priority = 2000, remap = false)
public abstract class XaeroMinimapFastHighlighterMixin {
}
