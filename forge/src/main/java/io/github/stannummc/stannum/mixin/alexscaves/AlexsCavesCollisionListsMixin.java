package io.github.stannummc.stannum.mixin.alexscaves;

import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = Entity.class, priority = 900, remap = false)
abstract class AlexsCavesCollisionListsMixin {}
