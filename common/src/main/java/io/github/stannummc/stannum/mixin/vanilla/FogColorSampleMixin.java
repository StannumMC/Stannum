package io.github.stannummc.stannum.mixin.vanilla;

import net.minecraft.client.renderer.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Marker Mixin triggering {@code FogColorSamplePatcher.patch(ClassNode)} in {@code postApply}
 * after default-priority mixins (such as Embeddium++ {@code skyblueband.FogRendererMixin}) have applied.
 */
@Mixin(value = FogRenderer.class, priority = 2000, remap = false)
abstract class FogColorSampleMixin {
}
