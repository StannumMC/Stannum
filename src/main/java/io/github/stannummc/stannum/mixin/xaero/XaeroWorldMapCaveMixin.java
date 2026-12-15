package io.github.stannummc.stannum.mixin.xaero;

import io.github.stannummc.stannum.compat.xaero.XaeroCaveStabilizer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import xaero.map.MapProcessor;
import xaero.map.MapWriter;

@Pseudo
@Mixin(value = MapWriter.class, remap = false)
abstract class XaeroWorldMapCaveMixin {
    @Shadow(remap = false)
    private MapProcessor mapProcessor;

    @Shadow(remap = false)
    private int writingLayer;

    @ModifyConstant(
            method = "onRender(Lxaero/map/biome/BiomeColorCalculator;Lxaero/map/region/OverlayManager;)V",
            constant = @Constant(longValue = XaeroCaveStabilizer.UPSTREAM_RENDER_BUDGET_NS_PER_MS),
            require = 0
    )
    private long stannum$smoothCaveRenderBudget(long originalNsPerMs) {
        MapProcessor processor = this.mapProcessor;
        boolean inCave = this.writingLayer != Integer.MAX_VALUE
                || (processor != null && processor.getCurrentCaveLayer() != Integer.MAX_VALUE);
        return inCave ? XaeroCaveStabilizer.CAVE_RENDER_BUDGET_NS_PER_MS
                : XaeroCaveStabilizer.renderBudgetNsPerMs();
    }
}
