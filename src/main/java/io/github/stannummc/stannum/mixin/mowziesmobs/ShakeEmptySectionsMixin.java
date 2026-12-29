package io.github.stannummc.stannum.mixin.mowziesmobs;

import net.minecraft.world.level.entity.EntitySectionStorage;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = EntitySectionStorage.class, priority = 500, remap = false)
abstract class ShakeEmptySectionsMixin {}
