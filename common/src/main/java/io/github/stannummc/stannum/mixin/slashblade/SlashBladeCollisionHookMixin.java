package io.github.stannummc.stannum.mixin.slashblade;

import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Late-priority (2000) marker Mixin applied to {@link BlockBehaviour.BlockStateBase} after
 * SlashBlade's {@code MixinBlockBehaviour} (priority 1000) so {@code StannumMixinEngine#postApply}
 * can invoke {@link io.github.stannummc.stannum.compat.SlashBladeCollisionBytecodePatcher#patch}
 * to guard {@code getCollisionShape} ({@code m_60742_}) and {@code getVisualShape} ({@code m_60771_})
 * before {@code CallbackInfoReturnable} allocation.
 */
@Mixin(value = BlockBehaviour.BlockStateBase.class, priority = 2000, remap = false)
public abstract class SlashBladeCollisionHookMixin {
}
