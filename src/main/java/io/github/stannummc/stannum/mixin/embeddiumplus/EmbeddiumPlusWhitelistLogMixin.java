package io.github.stannummc.stannum.mixin.embeddiumplus;

import net.minecraft.world.level.block.entity.BlockEntityType;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = BlockEntityType.class, priority = 900, remap = false)
abstract class EmbeddiumPlusWhitelistLogMixin {}
