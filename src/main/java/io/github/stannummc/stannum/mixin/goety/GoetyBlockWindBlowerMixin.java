package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.blocks.WindBlowerBlock;
import com.Polarice3.Goety.common.blocks.entities.WindBlowerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = WindBlowerBlockEntity.class, remap = false)
public abstract class GoetyBlockWindBlowerMixin {

    @Unique
    private int stannum$lastSyncedPower = -1;

    @Unique
    private Direction stannum$lastSyncedFacing;

    @Redirect(
            method = "tick()V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;m_7260_(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;I)V"
            )
    )
    private void stannum$gateIdleWindBlowerBlockUpdate(
            Level level,
            BlockPos pos,
            BlockState oldState,
            BlockState newState,
            int flags
    ) {
        if (newState.m_60734_() instanceof WindBlowerBlock) {
            int power = newState.m_61143_(WindBlowerBlock.POWER);
            Direction facing = newState.m_61143_(WindBlowerBlock.f_52588_);
            if (power == this.stannum$lastSyncedPower && facing == this.stannum$lastSyncedFacing) {
                return;
            }
            this.stannum$lastSyncedPower = power;
            this.stannum$lastSyncedFacing = facing;
        }
        level.m_7260_(pos, oldState, newState, flags);
    }

    @Redirect(
            method = "tick()V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;m_7731_(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z"
            )
    )
    private boolean stannum$skipUnchangedWindBlowerPoweredSetBlock(
            Level level,
            BlockPos pos,
            BlockState newState,
            int flags
    ) {
        if (level.f_46443_ || level.m_8055_(pos) == newState) {
            return false;
        }
        return level.m_7731_(pos, newState, flags);
    }
}
