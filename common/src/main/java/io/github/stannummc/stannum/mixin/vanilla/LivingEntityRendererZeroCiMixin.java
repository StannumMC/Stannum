package io.github.stannummc.stannum.mixin.vanilla;

import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Anchor mixin triggering {@link io.github.stannummc.stannum.engine.render.LivingEntityRendererZeroCiPatcher}
 * in {@code postApply} at priority {@code 1500} (strictly after modpack {@code @Inject} handlers
 * have been woven into {@code LivingEntityRenderer.m_7392_} and {@code m_7523_}).
 */
@Mixin(value = LivingEntityRenderer.class, priority = 1500, remap = false)
public abstract class LivingEntityRendererZeroCiMixin {
}
