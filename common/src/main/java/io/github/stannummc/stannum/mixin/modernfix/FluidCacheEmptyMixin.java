package io.github.stannummc.stannum.mixin.modernfix;

import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = {BlockBehaviour.class, BlockBehaviour.BlockStateBase.class}, priority = 900, remap = false)
abstract class FluidCacheEmptyMixin {}
