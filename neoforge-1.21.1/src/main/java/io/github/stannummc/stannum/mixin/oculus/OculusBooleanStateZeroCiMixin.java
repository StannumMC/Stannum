package io.github.stannummc.stannum.mixin.oculus;

import org.spongepowered.asm.mixin.Mixin;

/**
 * Post-apply anchor (priority 1500, running after Mekalus's {@code MixinBooleanState})
 * eliminating {@code CallbackInfo} allocations in {@code GlStateManager$BooleanState.setEnabled}
 * via {@link io.github.stannummc.stannum.engine.BooleanStateCirPatcher#patch}.
 */
@Mixin(targets = "com.mojang.blaze3d.platform.GlStateManager$BooleanState", priority = 1500, remap = false)
abstract class OculusBooleanStateZeroCiMixin {}
