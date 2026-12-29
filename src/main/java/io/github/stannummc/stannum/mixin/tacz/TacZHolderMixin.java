package io.github.stannummc.stannum.mixin.tacz;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.tacz.guns.entity.sync.core.SyncedEntityData", priority = 500, remap = false)
abstract class TacZHolderMixin {}
