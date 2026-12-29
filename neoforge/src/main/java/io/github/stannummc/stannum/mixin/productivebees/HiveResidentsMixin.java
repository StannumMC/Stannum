package io.github.stannummc.stannum.mixin.productivebees;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "cy.jdkdigital.productivebees.common.block.entity.AdvancedBeehiveBlockEntityAbstract", remap = false)
abstract class HiveResidentsMixin {}
