package io.github.stannummc.stannum.mixin.productivelib;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "cy.jdkdigital.productivelib.common.block.entity.UpgradeableBlockEntity", remap = false)
public interface UpgradeSlotsMixin {}
