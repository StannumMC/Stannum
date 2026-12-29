package io.github.stannummc.stannum.mixin.touhoulittlemaid;

import net.minecraftforge.event.level.LevelEvent.PotentialSpawns;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = PotentialSpawns.class, priority = 500, remap = false)
abstract class MaidSpawnListMixin {}
