package io.github.stannummc.stannum.mixin.minetreasure;

import io.github.stannummc.stannum.compat.MineTreasureCleanup;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Schedules deferred Mine Treasure chest skin cleanup when a vanilla {@link BarrelBlock} is removed.
 * Non-cancellable and read-only; actual entity verification happens on the next server tick so Lootr's
 * same-tick barrel conversion completes untouched.
 */
@Mixin(value = BarrelBlock.class, remap = false)
public abstract class MineTreasureBarrelRemoveMixin {
    @Inject(method = "m_6810_", at = @At("TAIL"), remap = false)
    private void stannum$onBarrelRemoved(BlockState oldState, Level level, BlockPos pos,
                                         BlockState newState, boolean isMoving, CallbackInfo ci) {
        MineTreasureCleanup.onBarrelRemoved(oldState, level, pos, newState);
    }
}
