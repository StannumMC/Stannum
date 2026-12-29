package io.github.stannummc.stannum.mixin.mugging;

import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = Entity.class, priority = 500, remap = false)
abstract class MuggingDistanceMixin {}
