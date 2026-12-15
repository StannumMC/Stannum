package io.github.stannummc.stannum.mixin.etf;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/**
 * Late-priority (2000) postApply host fixing ETF hot allocations:
 * {@code ETFUtils2.res}, {@code ETFApi.getBlockEntityTypeToTranslationKey}, and
 * {@code ResourceLocation.isValidPath} dead {@code CallbackInfoReturnable} allocation on valid paths
 * via {@link io.github.stannummc.stannum.engine.render.EmfEtfCachePatcher#patchPostApply}.
 */
@Pseudo
@Mixin(targets = {
        "traben.entity_texture_features.utils.ETFUtils2",
        "traben.entity_texture_features.ETFApi",
        "net.minecraft.resources.ResourceLocation"
}, priority = 2000, remap = false)
public abstract class EtfAllocFixMixin {
}
