package io.github.stannummc.stannum.mixin.occultism;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.klikli_dev.occultism.common.entity.ai.goal.FallbackDepositToControllerGoal", remap = false)
abstract class StorageProxyScanMixin {}
