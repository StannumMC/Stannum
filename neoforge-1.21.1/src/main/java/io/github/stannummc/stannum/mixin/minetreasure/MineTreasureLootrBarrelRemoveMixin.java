package io.github.stannummc.stannum.mixin.minetreasure;

import io.github.stannummc.stannum.compat.MineTreasureCleanup;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Schedules deferred Mine Treasure chest skin cleanup when a Lootr {@code LootrBarrelBlock} is removed.
 * Required because Lootr 0.7.x overrides {@code onRemove} ({@code onRemove}) without calling {@code super.onRemove}.
 */
@Mixin(targets = "noobanidus.mods.lootr.common.block.LootrBarrelBlock", remap = false)
public abstract class MineTreasureLootrBarrelRemoveMixin {
    @Inject(method = "onRemove", at = @At("TAIL"), remap = false)
    private void stannum$onLootrBarrelRemoved(BlockState oldState, Level level, BlockPos pos,
                                              BlockState newState, boolean isMoving, CallbackInfo ci) {
        MineTreasureCleanup.onBarrelRemoved(oldState, level, pos, newState);
    }
}
