package io.github.stannummc.stannum.mixin.touhoulittlemaid;

import net.minecraftforge.event.ForgeEventFactory;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = ForgeEventFactory.class, priority = 500, remap = false)
abstract class MaidSpawnFactoryMixin {}
