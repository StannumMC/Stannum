package io.github.stannummc.stannum.mixin.relics;

import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;

/** Install the dry-block guard after Relics merges its fluid collision callback. */
@Mixin(value = BlockBehaviour.BlockStateBase.class, priority = 2100, remap = false)
abstract class RelicsFluidCollisionMixin {}
