package io.github.stannummc.stannum.mixin.goetycataclysm;

import com.Polarice3.goety_cataclysm.common.entities.util.AbyssMark;
import io.github.stannummc.stannum.compat.goety.addons.GoetyCataclysmCompat;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Optimizes {@link AbyssMark}:
 * <ul>
 *   <li>Throttles empty {@code inflate(16.0F)} target searches on the server to every 5 ticks.</li>
 *   <li>Tracks client countdown locally in a plain {@code int} field so client {@code setLifespan}
 *       never write-locks or dirties {@code SynchedEntityData} while preserving renderer countdown
 *       and server sync updates.</li>
 * </ul>
 */
@Mixin(value = AbyssMark.class, remap = false)
public abstract class GoetyCataclysmAbyssMarkMixin extends Entity {
    @Shadow(remap = false)
    private Entity finalTarget;

    @Shadow(remap = false)
    private UUID targetId;

    @Shadow(remap = false)
    public abstract int getLifespan();

    @Unique
    private int stannum$nextTargetScanTick;
    @Unique
    private int stannum$clientLifespan = Integer.MIN_VALUE;
    @Unique
    private int stannum$lastSyncedLifespan = Integer.MIN_VALUE;

    protected GoetyCataclysmAbyssMarkMixin(EntityType<?> type, Level level) {
        super(type, level);
    }

    @Redirect(
            method = "m_8119_()V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;m_45976_(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"
            )
    )
    private <T extends Entity> List<T> stannum$throttledAbyssMarkScan(
            Level level, Class<T> entityClass, AABB box) {
        if (entityClass != Entity.class) {
            return level.m_45976_(entityClass, box);
        }
        if (this.f_19797_ < this.stannum$nextTargetScanTick) {
            return Collections.emptyList();
        }
        LivingEntity match = GoetyCataclysmCompat.findLastOwnedTarget(level, box, this);
        if (match != null) {
            this.finalTarget = match;
            this.targetId = match.m_20148_();
        } else {
            this.stannum$nextTargetScanTick = this.f_19797_ + 5;
        }
        return Collections.emptyList();
    }

    @Inject(method = "getLifespan()I", at = @At("RETURN"), cancellable = true)
    private void stannum$readLocalClientLifespan(CallbackInfoReturnable<Integer> cir) {
        if (this.m_9236_().f_46443_) {
            int synced = cir.getReturnValueI();
            if (this.stannum$clientLifespan == Integer.MIN_VALUE
                    || synced != this.stannum$lastSyncedLifespan) {
                this.stannum$lastSyncedLifespan = synced;
                this.stannum$clientLifespan = synced;
            }
            cir.setReturnValue(this.stannum$clientLifespan);
        }
    }

    @Inject(method = "setLifespan(I)V", at = @At("HEAD"), cancellable = true)
    private void stannum$writeLocalClientLifespan(int lifespan, CallbackInfo ci) {
        if (this.m_9236_().f_46443_) {
            if (this.stannum$lastSyncedLifespan == Integer.MIN_VALUE) {
                this.getLifespan();
            }
            this.stannum$clientLifespan = lifespan;
            ci.cancel();
        }
    }
}
