package io.github.stannummc.stannum.mixin.vanilla;

import net.minecraft.client.renderer.entity.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Anchor mixin for {@link io.github.stannummc.stannum.engine.render.EntityRendererCullPatcher}.
 * Runs at priority 1500 (strictly after Iron's Spellbooks, Embeddium, and Mekalus).
 */
@Mixin(value = EntityRenderer.class, priority = 1500, remap = false)
public abstract class EntityRendererZeroAllocCullMixin {}
