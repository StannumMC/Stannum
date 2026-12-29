package io.github.stannummc.stannum.mixin.mutants;

import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = ResourceLocation.class, priority = 500, remap = false)
abstract class MutantShoulderIdsMixin {}
