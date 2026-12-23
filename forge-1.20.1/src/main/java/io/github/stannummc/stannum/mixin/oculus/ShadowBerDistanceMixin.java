package io.github.stannummc.stannum.mixin.oculus;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/**
 * Late-priority (2000) postApply host restoring Iris {@code entityShadowDistanceMultiplier}
 * BlockEntity distance culling on Embeddium via
 * {@link io.github.stannummc.stannum.engine.CagedMobsShadowPatcher#patchPostApply}.
 */
@Pseudo
@Mixin(targets = {
        "net.irisshaders.iris.shadows.ShadowRenderer",
        "net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher"
}, priority = 2000, remap = false)
public abstract class ShadowBerDistanceMixin {
}
