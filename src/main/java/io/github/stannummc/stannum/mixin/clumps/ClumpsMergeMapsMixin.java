package io.github.stannummc.stannum.mixin.clumps;

import net.minecraft.world.entity.ExperienceOrb;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = ExperienceOrb.class, priority = 500, remap = false)
abstract class ClumpsMergeMapsMixin {}
