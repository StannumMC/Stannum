package io.github.stannummc.stannum.mixin.vanilla;

import net.minecraft.client.model.HierarchicalModel;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Anchor mixin for {@link io.github.stannummc.stannum.engine.render.HierarchicalModelCachePatcher}.
 */
@Mixin(value = HierarchicalModel.class, priority = 1500, remap = false)
public abstract class HierarchicalModelCacheMixin {}
