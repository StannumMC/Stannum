package io.github.stannummc.stannum.mixin.ftb;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "dev.ftb.mods.ftbquests.util.DeferredInventoryDetection", priority = 500, remap = false)
abstract class QuestInventoryDetectionMixin {}
