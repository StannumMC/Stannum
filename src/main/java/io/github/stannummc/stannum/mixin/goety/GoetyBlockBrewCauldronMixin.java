package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.blocks.entities.BrewCauldronBlockEntity;
import io.github.stannummc.stannum.compat.goety.common.GoetyChunkBlockEntityLookup;
import io.github.stannummc.stannum.compat.goety.common.GoetyCommonCompat;
import net.minecraft.core.BlockPos;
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

@Mixin(value = BrewCauldronBlockEntity.class, remap = false)
public abstract class GoetyBlockBrewCauldronMixin extends BlockEntity {

    @Shadow
    @Final
    private List<?> candlestickBlockEntityList;

    @Shadow
    public BrewCauldronBlockEntity.Mode mode;

    @Shadow
    public boolean isBrewing;

    @Shadow
    public int liquidColor;

    @Shadow
    public int capacity;

    @Shadow
    public int capacityUsed;

    @Shadow
    public int duration;

    @Shadow
    public int amplifier;

    @Shadow
    public int aoe;

    @Shadow
    public int heatTime;

    @Shadow
    public int totalCost;

    @Shadow
    public int soulTime;

    @Shadow
    public int quaff;

    @Shadow
    public int takeBrew;

    @Shadow
    public int update;

    @Shadow
    public float velocity;

    @Shadow
    public boolean isAquatic;

    @Shadow
    public boolean isFireProof;

    @Shadow
    public float lingering;

    @Shadow
    public abstract void markUpdated();

    @Unique
    private boolean stannum$candlestickScanned;

    @Unique
    private boolean stannum$syncInitialized;

    @Unique
    private BrewCauldronBlockEntity.Mode stannum$lastMode;

    @Unique
    private boolean stannum$lastBrewing;

    @Unique
    private boolean stannum$lastCrafting;

    @Unique
    private Object stannum$lastRecipe;

    @Unique
    private int stannum$lastLiquidColor;

    @Unique
    private int stannum$lastCapacity;

    @Unique
    private int stannum$lastCapacityUsed;

    @Unique
    private int stannum$lastDuration;

    @Unique
    private int stannum$lastAmplifier;

    @Unique
    private int stannum$lastAoe;

    @Unique
    private int stannum$lastHeatTime;

    @Unique
    private int stannum$lastTotalCost;

    @Unique
    private int stannum$lastSoulTime;

    @Unique
    private int stannum$lastQuaff;

    @Unique
    private int stannum$lastTakeBrew;

    @Unique
    private int stannum$lastUpdate;

    @Unique
    private int stannum$lastVelocityBits;

    @Unique
    private int stannum$lastLingeringBits;

    @Unique
    private boolean stannum$lastAquatic;

    @Unique
    private boolean stannum$lastFireProof;

    private GoetyBlockBrewCauldronMixin(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Inject(method = "findCandlesticks()V", at = @At("HEAD"), cancellable = true)
    private void stannum$fastFindCandlesticks(CallbackInfo ci) {
        Level level = this.f_58857_;
        if (level == null) {
            ci.cancel();
            return;
        }
        BrewCauldronBlockEntity self = (BrewCauldronBlockEntity) (Object) this;
        boolean active = this.isBrewing
                || this.mode == BrewCauldronBlockEntity.Mode.BREWING
                || GoetyCommonCompat.isBrewCauldronCrafting(self)
                || (this.mode != null && "CRAFTING".equals(this.mode.name()));
        if (!active && this.stannum$candlestickScanned) {
            long gameTime = level.m_46467_();
            if (((gameTime + this.f_58858_.m_121878_()) & 31L) != 0L) {
                ci.cancel();
                return;
            }
        }
        this.stannum$candlestickScanned = true;
        GoetyChunkBlockEntityLookup.collectSoulCandles(level, this.f_58858_, 8, this.candlestickBlockEntityList);
        ci.cancel();
    }

    @Inject(method = "markUpdated()V", at = @At("HEAD"))
    private void stannum$recordSyncedSnapshot(CallbackInfo ci) {
        BrewCauldronBlockEntity self = (BrewCauldronBlockEntity) (Object) this;
        this.stannum$syncInitialized = true;
        this.stannum$lastMode = this.mode;
        this.stannum$lastBrewing = this.isBrewing;
        this.stannum$lastCrafting = GoetyCommonCompat.isBrewCauldronCrafting(self);
        this.stannum$lastRecipe = GoetyCommonCompat.getBrewCauldronRecipe(self);
        this.stannum$lastLiquidColor = this.liquidColor;
        this.stannum$lastCapacity = this.capacity;
        this.stannum$lastCapacityUsed = this.capacityUsed;
        this.stannum$lastDuration = this.duration;
        this.stannum$lastAmplifier = this.amplifier;
        this.stannum$lastAoe = this.aoe;
        this.stannum$lastHeatTime = this.heatTime;
        this.stannum$lastTotalCost = this.totalCost;
        this.stannum$lastSoulTime = this.soulTime;
        this.stannum$lastQuaff = this.quaff;
        this.stannum$lastTakeBrew = this.takeBrew;
        this.stannum$lastUpdate = this.update;
        this.stannum$lastVelocityBits = Float.floatToRawIntBits(this.velocity);
        this.stannum$lastLingeringBits = Float.floatToRawIntBits(this.lingering);
        this.stannum$lastAquatic = this.isAquatic;
        this.stannum$lastFireProof = this.isFireProof;
    }

    @Redirect(
            method = "tick()V",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/Polarice3/Goety/common/blocks/entities/BrewCauldronBlockEntity;markUpdated()V"
            )
    )
    private void stannum$gateIdleTickMarkUpdated(BrewCauldronBlockEntity self) {
        if (this.stannum$hasSyncedStateChanged(self)) {
            this.markUpdated();
        }
    }

    @Unique
    private boolean stannum$hasSyncedStateChanged(BrewCauldronBlockEntity self) {
        if (!this.stannum$syncInitialized) {
            return true;
        }
        return this.mode != this.stannum$lastMode
                || this.isBrewing != this.stannum$lastBrewing
                || this.heatTime != this.stannum$lastHeatTime
                || this.soulTime != this.stannum$lastSoulTime
                || this.totalCost != this.stannum$lastTotalCost
                || this.liquidColor != this.stannum$lastLiquidColor
                || this.capacity != this.stannum$lastCapacity
                || this.capacityUsed != this.stannum$lastCapacityUsed
                || this.update != this.stannum$lastUpdate
                || this.takeBrew != this.stannum$lastTakeBrew
                || this.duration != this.stannum$lastDuration
                || this.amplifier != this.stannum$lastAmplifier
                || this.aoe != this.stannum$lastAoe
                || this.quaff != this.stannum$lastQuaff
                || this.isAquatic != this.stannum$lastAquatic
                || this.isFireProof != this.stannum$lastFireProof
                || Float.floatToRawIntBits(this.velocity) != this.stannum$lastVelocityBits
                || Float.floatToRawIntBits(this.lingering) != this.stannum$lastLingeringBits
                || GoetyCommonCompat.isBrewCauldronCrafting(self) != this.stannum$lastCrafting
                || GoetyCommonCompat.getBrewCauldronRecipe(self) != this.stannum$lastRecipe;
    }
}
