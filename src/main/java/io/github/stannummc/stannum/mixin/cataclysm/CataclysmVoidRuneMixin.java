package io.github.stannummc.stannum.mixin.cataclysm;

import com.github.L_Ender.cataclysm.entity.projectile.Void_Rune_Entity;
import com.github.L_Ender.cataclysm.init.ModSounds;
import io.github.stannummc.stannum.compat.CataclysmCompat;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Pseudo
@Mixin(value = Void_Rune_Entity.class, remap = false)
public abstract class CataclysmVoidRuneMixin extends Entity {
    @Shadow(remap = false) private int warmupDelayTicks;
    @Shadow(remap = false) private boolean sentSpikeEvent;
    @Shadow(remap = false) private int lifeTicks;
    @Shadow(remap = false) private boolean clientSideAttackStarted;
    @Shadow(remap = false) public float activateProgress;
    @Shadow(remap = false) public float prevactivateProgress;

    protected CataclysmVoidRuneMixin(EntityType<?> type, Level level) {
        super(type, level);
    }

    @Shadow(remap = false)
    public abstract boolean isActivate();

    @Shadow(remap = false)
    public abstract void setActivate(boolean activate);

    @Shadow(remap = false)
    private void damage(LivingEntity target) {
        throw new AssertionError();
    }

    @Inject(
            method = "m_8119_()V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/Entity;m_8119_()V",
                    shift = At.Shift.AFTER
            ),
            cancellable = true
    )
    private void stannum$fastTick(CallbackInfo ci) {
        if (!CataclysmCompat.VOID_RUNE_ENABLED) {
            return;
        }
        ci.cancel();

        this.prevactivateProgress = this.activateProgress;
        if (this.isActivate() && this.activateProgress > 0.0F) {
            this.activateProgress -= 1.0F;
        }

        Level level = this.m_9236_();
        if (level.f_46443_) {
            if (this.clientSideAttackStarted) {
                --this.lifeTicks;
                if (!this.isActivate() && this.activateProgress < 10.0F) {
                    this.activateProgress += 1.0F;
                }
                if (this.lifeTicks == 33) {
                    BlockState state = level.m_8055_(this.m_20183_().m_7495_());
                    if (state.m_60799_() != RenderShape.INVISIBLE) {
                        int budget = CataclysmCompat.acquireVoidRuneDebrisBudget(level.m_46467_());
                        if (budget > 0) {
                            BlockParticleOption particle = new BlockParticleOption(ParticleTypes.f_123794_, state);
                            double baseX = this.m_20185_();
                            double y = this.m_20186_() + 0.03D;
                            double baseZ = this.m_20189_();
                            double halfWidth = (double) this.m_20205_() * 0.5D;
                            RandomSource rng = this.f_19796_;
                            for (int i = 0; i < budget; ++i) {
                                double x = baseX + (rng.m_188500_() * 2.0D - 1.0D) * halfWidth;
                                double z = baseZ + (rng.m_188500_() * 2.0D - 1.0D) * halfWidth;
                                double vx = rng.m_188583_() * 0.07D;
                                double vy = rng.m_188583_() * 0.07D;
                                double vz = rng.m_188583_() * 0.07D;
                                level.m_7106_(particle, x, y, z, vx, vy, vz);
                            }
                        }
                    }
                }
                if (this.lifeTicks == 14) {
                    this.setActivate(true);
                    double baseX = this.m_20185_();
                    double baseY = this.m_20186_() + 0.05D;
                    double baseZ = this.m_20189_();
                    double halfWidth = (double) this.m_20205_() * 0.5D;
                    RandomSource rng = this.f_19796_;
                    for (int j = 0; j < 12; ++j) {
                        double x = baseX + (rng.m_188500_() * 2.0D - 1.0D) * halfWidth;
                        double y = baseY + rng.m_188500_();
                        double z = baseZ + (rng.m_188500_() * 2.0D - 1.0D) * halfWidth;
                        double vx = (rng.m_188500_() * 2.0D - 1.0D) * 0.3D;
                        double vy = 0.3D + rng.m_188500_() * 0.3D;
                        double vz = (rng.m_188500_() * 2.0D - 1.0D) * 0.3D;
                        level.m_7106_(ParticleTypes.f_123789_, x, y, z, vx, vy, vz);
                    }
                }
            }
        } else if (--this.warmupDelayTicks < 0) {
            if (this.warmupDelayTicks == -10 && this.isActivate()) {
                this.setActivate(false);
            }
            if (this.warmupDelayTicks < -10 && this.warmupDelayTicks > -30 && this.f_19797_ % 5 == 0) {
                List<LivingEntity> targets = level.m_45976_(
                        LivingEntity.class, this.m_20191_().m_82377_(0.2D, 0.0D, 0.2D));
                for (int i = 0, n = targets.size(); i < n; ++i) {
                    this.damage(targets.get(i));
                }
            }
            if (!this.sentSpikeEvent) {
                level.m_7605_(this, (byte) 4);
                this.sentSpikeEvent = true;
            }
            if (--this.lifeTicks < 0) {
                this.m_146870_();
            }
        }
    }

    @Inject(
            method = "m_7822_(B)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/Entity;m_7822_(B)V",
                    shift = At.Shift.AFTER
            ),
            cancellable = true
    )
    private void stannum$capRisingSound(byte id, CallbackInfo ci) {
        if (!CataclysmCompat.VOID_RUNE_ENABLED || id != 4) {
            return;
        }
        ci.cancel();
        this.clientSideAttackStarted = true;
        if (!this.m_20067_()) {
            Level level = this.m_9236_();
            if (CataclysmCompat.acquireVoidRuneSoundSlot(level.m_46467_())) {
                level.m_7785_(
                        this.m_20185_(),
                        this.m_20186_(),
                        this.m_20189_(),
                        ModSounds.VOID_RUNE_RISING.get(),
                        this.m_5720_(),
                        0.5F,
                        this.f_19796_.m_188501_() * 0.2F + 0.85F,
                        false);
            }
        }
    }
}
