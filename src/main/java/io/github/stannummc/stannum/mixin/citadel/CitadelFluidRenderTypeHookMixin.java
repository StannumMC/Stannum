package io.github.stannummc.stannum.mixin.citadel;

import net.minecraft.client.renderer.ItemBlockRenderTypes;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Late-priority (2000) marker Mixin applied to {@link ItemBlockRenderTypes} after Citadel's
 * {@code ItemBlockRenderTypesMixin} (priority 1000) so {@code StannumMixinEngine#postApply}
 * can invoke {@link io.github.stannummc.stannum.compat.FluidRenderTypeEventBytecodePatcher#patchCitadel}
 * to guard {@code m_109287_} before {@code CallbackInfoReturnable} and {@code EventGetFluidRenderType} allocation.
 */
@Mixin(value = ItemBlockRenderTypes.class, priority = 2000, remap = false)
public abstract class CitadelFluidRenderTypeHookMixin {
}
