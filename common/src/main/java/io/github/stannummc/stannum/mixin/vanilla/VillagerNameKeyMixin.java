package io.github.stannummc.stannum.mixin.vanilla;

import net.minecraft.world.entity.npc.Villager;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = Villager.class, remap = false)
abstract class VillagerNameKeyMixin {}
