package io.github.stannummc.stannum.mixin.kubejs;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "dev.latvian.mods.kubejs.block.entity.EnergyStorageAttachment", remap = false)
abstract class EnergyRecipientsMixin {}
