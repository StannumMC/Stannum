package io.github.stannummc.stannum.mixin.vanilla;

import net.minecraft.client.renderer.block.model.ItemModelGenerator;
import org.spongepowered.asm.mixin.Mixin;

/** Directs the Mixin engine to check the item span loop after other injections. */
@Mixin(value = ItemModelGenerator.class, remap = false)
abstract class ItemModelGeneratorMixin {}
