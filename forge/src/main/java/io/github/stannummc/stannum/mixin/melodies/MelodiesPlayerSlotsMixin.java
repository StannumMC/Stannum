package io.github.stannummc.stannum.mixin.melodies;

import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = Player.class, priority = 500, remap = false)
abstract class MelodiesPlayerSlotsMixin {}
