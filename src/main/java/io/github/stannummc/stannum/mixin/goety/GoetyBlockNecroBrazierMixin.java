package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.blocks.entities.NecroBrazierBlockEntity;
import com.Polarice3.Goety.common.crafting.BrazierRecipe;
import io.github.stannummc.stannum.compat.goety.common.GoetyChunkBlockEntityLookup;
import io.github.stannummc.stannum.compat.goety.common.GoetyCommonCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(value = NecroBrazierBlockEntity.class, remap = false)
public abstract class GoetyBlockNecroBrazierMixin extends BlockEntity {

    @Shadow
    @Final
    private List<?> candlestickBlockEntityList;

    @Shadow
    public BrazierRecipe recipe;

    @Shadow
    public ResourceLocation recipeId;

    @Shadow
    public int currentTime;

    @Shadow
    public abstract boolean isEmpty();

    @Unique
    private boolean stannum$candlestickScanned;

    private GoetyBlockNecroBrazierMixin(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Inject(method = "tick()V", at = @At("HEAD"), cancellable = true)
    private void stannum$skipClientBrazierCubicScan(CallbackInfo ci) {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            ci.cancel();
        }
    }

    @Inject(method = "findCandlesticks()V", at = @At("HEAD"), cancellable = true)
    private void stannum$fastFindCandlesticks(CallbackInfo ci) {
        Level level = this.f_58857_;
        if (level == null || level.f_46443_) {
            ci.cancel();
            return;
        }
        boolean idle = this.recipe == null && this.recipeId == null && this.currentTime == 0 && this.isEmpty();
        if (idle && this.stannum$candlestickScanned) {
            if (((level.m_46467_() + this.f_58858_.m_121878_()) & 31L) != 0L) {
                ci.cancel();
                return;
            }
        }
        this.stannum$candlestickScanned = true;
        GoetyChunkBlockEntityLookup.collectSoulCandles(level, this.f_58858_, 8, this.candlestickBlockEntityList);
        ci.cancel();
    }

    @Inject(method = "stopBrazier(Z)V", at = @At("HEAD"), cancellable = true)
    private void stannum$skipIdleStopBrazierSyncStorm(boolean finished, CallbackInfo ci) {
        NecroBrazierBlockEntity self = (NecroBrazierBlockEntity) (Object) this;
        if (!finished
                && this.recipe == null
                && this.recipeId == null
                && this.currentTime == 0
                && !GoetyCommonCompat.isBrazierPlayingSound(self)
                && this.isEmpty()) {
            ci.cancel();
        }
    }

    @Redirect(
            method = "tick()V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;m_7731_(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z"
            )
    )
    private boolean stannum$skipUnchangedBrazierLitSetBlock(Level level, BlockPos pos, BlockState newState, int flags) {
        if (level.f_46443_ || level.m_8055_(pos) == newState) {
            return false;
        }
        return level.m_7731_(pos, newState, flags);
    }
}
