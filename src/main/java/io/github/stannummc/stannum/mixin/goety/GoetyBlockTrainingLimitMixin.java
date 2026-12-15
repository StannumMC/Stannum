package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.blocks.entities.TrainingBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = TrainingBlockEntity.class, remap = false)
public abstract class GoetyBlockTrainingLimitMixin {

    @Unique
    private long stannum$lastLimitTick = Long.MIN_VALUE;

    @Unique
    private boolean stannum$cachedSummonLimit;

    @Redirect(
            method = "tick(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lcom/Polarice3/Goety/common/blocks/entities/TrainingBlockEntity;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/Polarice3/Goety/common/blocks/entities/TrainingBlockEntity;summonLimit()Z"
            )
    )
    private boolean stannum$throttleAndDeduplicateSummonLimit(
            TrainingBlockEntity target,
            Level level,
            BlockPos pos,
            BlockState blockState,
            TrainingBlockEntity blockEntity
    ) {
        if (level == null) {
            return target.summonLimit();
        }
        long now = level.m_46467_();
        if (now == this.stannum$lastLimitTick) {
            return this.stannum$cachedSummonLimit;
        }
        boolean aboutToSpawn = target.trainAmount > 0 && (target.trainTime + 1) >= target.getMaxTrainTime();
        if (!aboutToSpawn && this.stannum$lastLimitTick != Long.MIN_VALUE) {
            long age = now - this.stannum$lastLimitTick;
            if (age >= 0L && age < 20L) {
                return this.stannum$cachedSummonLimit;
            }
        }
        boolean result = target.summonLimit();
        this.stannum$lastLimitTick = now;
        this.stannum$cachedSummonLimit = result;
        return result;
    }

    @Redirect(
            method = "tick(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lcom/Polarice3/Goety/common/blocks/entities/TrainingBlockEntity;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;m_7731_(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z"
            )
    )
    private boolean stannum$skipUnchangedTrainingPoweredSetBlock(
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
