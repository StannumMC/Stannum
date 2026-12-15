package io.github.stannummc.stannum.mixin.xaero;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/**
 * Late-priority (2000) multi-target postApply host for Xaero's WorldMap render-thread optimizations
 * via {@link io.github.stannummc.stannum.engine.XaeroFastMapPatcher#patchPostApply}.
 */
@Pseudo
@Mixin(targets = {
        "xaero.map.region.texture.LeafRegionTexture",
        "xaero.map.MapProcessor",
        "xaero.map.highlight.DimensionHighlighterHandler",
        "xaero.map.biome.BiomeColorCalculator",
        "xaero.map.MapWriter",
        "xaero.map.core.XaeroWorldMapCore"
}, priority = 2000, remap = false)
public abstract class XaeroFastMapMixin {
}
