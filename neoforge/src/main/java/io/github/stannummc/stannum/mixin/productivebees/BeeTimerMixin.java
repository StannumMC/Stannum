package io.github.stannummc.stannum.mixin.productivebees;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "net.minecraft.world.level.block.entity.BeehiveBlockEntity$BeeData", remap = false)
abstract class BeeTimerMixin {}
