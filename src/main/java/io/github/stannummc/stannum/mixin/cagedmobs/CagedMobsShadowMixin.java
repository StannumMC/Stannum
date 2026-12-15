package io.github.stannummc.stannum.mixin.cagedmobs;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/**
 * Late-priority (2000) postApply host skipping Caged Mobs miniature inner-entity rendering during
 * Oculus/Mekalus shadow passes via
 * {@link io.github.stannummc.stannum.engine.CagedMobsShadowPatcher#patchPostApply}.
 */
@Pseudo
@Mixin(targets = "com.corgam.cagedmobs.blocks.mob_cage.MobCageRenderer", priority = 2000, remap = false)
public abstract class CagedMobsShadowMixin {
}
