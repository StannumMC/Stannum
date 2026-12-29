package io.github.stannummc.stannum.mixin.create;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.simibubi.create.content.logistics.packagerLink.LogisticallyLinkedBehaviour", remap = false)
abstract class LogisticsSnapshotMixin {}
