package io.github.stannummc.stannum.mixin.forge;

import net.minecraftforge.registries.ForgeRegistry;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = ForgeRegistry.class, priority = 500, remap = false)
abstract class ForgeOwnerKeyMixin {}
