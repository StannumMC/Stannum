package io.github.stannummc.stannum.mixin.embeddium;

import io.github.stannummc.stannum.config.PerformanceSettings;
import me.jellysquid.mods.sodium.client.render.chunk.region.RenderRegion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(value = RenderRegion.DeviceResources.class, remap = false)
abstract class RenderRegionCapacityMixin {
    @ModifyConstant(method = "<init>", constant = {@Constant(intValue = 193536), @Constant(intValue = 145152)})
    private int stannum$initialRegionReserve(int units) {
        return units * PerformanceSettings.active().regionReservePercent() / 100;
    }
}
