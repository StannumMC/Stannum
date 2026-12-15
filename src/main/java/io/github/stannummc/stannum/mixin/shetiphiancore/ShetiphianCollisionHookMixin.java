package io.github.stannummc.stannum.mixin.shetiphiancore;

import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Late-priority (2000) marker Mixin applied to {@link BlockBehaviour} after ShetiPhianCore's
 * {@code SPC_CarpetPassthrough} (priority 1000) so {@code StannumMixinEngine#postApply} can invoke
 * {@link io.github.stannummc.stannum.compat.ShetiphianCollisionBytecodePatcher#patch} to guard
 * {@code getCollisionShape} ({@code m_5939_}) before {@code CallbackInfoReturnable} allocation.
 */
@Mixin(value = BlockBehaviour.class, priority = 2000, remap = false)
public abstract class ShetiphianCollisionHookMixin {
}
