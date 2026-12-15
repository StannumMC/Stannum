package io.github.stannummc.stannum.mixin.forge;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/**
 * Late-priority (2000) postApply host adding a static-shape per-instance {@code AABB} cache
 * override of {@code IForgeBlockEntity.getRenderBoundingBox()} onto {@code BlockEntity} via
 * {@link io.github.stannummc.stannum.engine.render.BlockEntityRenderBbPatcher#patchPostApply}.
 */
@Pseudo
@Mixin(targets = "net.minecraft.world.level.block.entity.BlockEntity", priority = 2000, remap = false)
public abstract class BlockEntityRenderBbMixin {
}
