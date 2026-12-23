package io.github.stannummc.stannum.mixin.emf;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/**
 * Late-priority (2000) postApply host optimizing EMF entity/block-entity hot allocations via
 * {@link io.github.stannummc.stannum.engine.render.EmfEtfCachePatcher#patchPostApply}:
 * <ul>
 *   <li>Caches {@code BlockEntity.emf$getTypeString()} ({@code Object.toString()} allocation storm).</li>
 *   <li>Replaces per-entity {@code EMFAnimationEntityContext$IterationContext} record allocations
 *       in {@code LivingEntityRenderer} with a reusable per-renderer {@code SavedIteration} buffer.</li>
 * </ul>
 */
@Pseudo
@Mixin(
        targets = {
                "net.minecraft.world.level.block.entity.BlockEntity",
                "traben.entity_model_features.models.animation.EMFAnimationEntityContext",
                "net.minecraft.client.renderer.entity.LivingEntityRenderer"
        },
        priority = 2000,
        remap = false
)
public abstract class EmfTypeStringCacheMixin {
}
