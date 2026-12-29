package io.github.stannummc.stannum.mixin.quark;

import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = Level.class, priority = 500, remap = false)
abstract class QuarkLevelReadMixin {}
