package io.github.stannummc.stannum.mixin.mowziesmobs;

import net.minecraft.world.entity.ai.attributes.AttributeMap;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = AttributeMap.class, priority = 500, remap = false)
abstract class AttributeMapFactoryMixin {}
