package io.github.stannummc.stannum.mixin.goetycataclysm;

import com.Polarice3.goety_cataclysm.common.entities.projectiles.StormSerpent;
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
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Throttles empty target searches (5 ticks) and replaces {@code ArrayList + Comparator + Stream}
 * in {@link StormSerpent#m_8119_()} with a zero-allocation closest-{@code distanceToSqr} scan,
 * leaving {@code LivingEntity.class} strike-frame hitboxes untouched.
 */
@Mixin(value = StormSerpent.class, remap = false)
public abstract class GoetyCataclysmStormSerpentMixin extends Entity {
    @Shadow(remap = false)
    public Entity finalTarget;

    @Shadow(remap = false)
    public UUID targetId;

    @Unique
    private int stannum$nextTargetScanTick;

    protected GoetyCataclysmStormSerpentMixin(EntityType<?> type, Level level) {
        super(type, level);
    }

    @Redirect(
            method = "m_8119_()V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;m_45976_(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"
            )
    )
    private <T extends Entity> List<T> stannum$throttledSerpentTargetScan(
            Level level, Class<T> entityClass, AABB box) {
        if (entityClass != Entity.class) {
            return level.m_45976_(entityClass, box);
        }
        if (this.f_19797_ < this.stannum$nextTargetScanTick) {
            return Collections.emptyList();
        }
        LivingEntity best = GoetyCataclysmCompat.findClosestOwnedTarget(level, box, this, null);
        if (best != null) {
            this.finalTarget = best;
            this.targetId = best.m_20148_();
        } else {
            this.stannum$nextTargetScanTick = this.f_19797_ + 5;
        }
        return Collections.emptyList();
    }
}
