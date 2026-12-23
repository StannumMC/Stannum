package io.github.stannummc.stannum.mixin.goetycataclysm;

import com.Polarice3.goety_cataclysm.common.entities.projectiles.WitherHomingMissile;
import io.github.stannummc.stannum.compat.goety.addons.GoetyCataclysmCompat;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Fixes the inverted {@code if/else} target-search bug in {@link WitherHomingMissile#m_8119_()}
 * across both {@code 1.6.4} and {@code 1.9.3}:
 * <ul>
 *   <li>Skips the 32x32x32 world entity scan completely when {@code finalTarget} is already alive.</li>
 *   <li>Uses a throttled (4-tick on empty) zero-allocation closest-{@code distanceToSqr} loop
 *       preserving {@code PartEntity} + {@code MobUtil.ownedPredicate} + {@code canHitEntity}.</li>
 *   <li>Prevents client-side {@code setFuse} on {@code 1.9.3} from dirtying {@code SynchedEntityData}.</li>
 * </ul>
 */
@Mixin(value = WitherHomingMissile.class, remap = false)
public abstract class GoetyCataclysmWitherMissileMixin extends Projectile {
    @Shadow(remap = false)
    private Entity finalTarget;

    @Shadow(remap = false)
    private UUID targetId;

    @Unique
    private int stannum$nextTargetScanTick;

    protected GoetyCataclysmWitherMissileMixin(EntityType<? extends Projectile> type, Level level) {
        super(type, level);
    }

    @Shadow
    protected abstract boolean m_5603_(Entity entity);

    @Redirect(
            method = "m_8119_()V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;m_45976_(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"
            )
    )
    private <T extends Entity> List<T> stannum$fixInvertedElseTargetScan(
            Level level, Class<T> entityClass, AABB box) {
        if (entityClass != Entity.class) {
            return level.m_45976_(entityClass, box);
        }
        if (this.finalTarget != null
                && this.finalTarget.m_6084_()
                && !(this.finalTarget instanceof Player p && p.m_5833_())) {
            return Collections.emptyList();
        }
        this.finalTarget = null;
        this.targetId = null;

        if (this.f_19797_ < this.stannum$nextTargetScanTick) {
            return Collections.emptyList();
        }
        LivingEntity best = GoetyCataclysmCompat.findClosestOwnedTarget(level, box, this, this::m_5603_);
        if (best != null) {
            this.finalTarget = best;
            this.targetId = best.m_20148_();
        } else {
            this.stannum$nextTargetScanTick = this.f_19797_ + 4;
        }
        return Collections.emptyList();
    }

    @Dynamic("Present on Goety_Cataclysm 1.9.3+ only")
    @Inject(method = "setFuse(I)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void stannum$skipClientSetFuseDirtying(int fuse, CallbackInfo ci) {
        if (this.m_9236_().f_46443_) {
            ci.cancel();
        }
    }
}
