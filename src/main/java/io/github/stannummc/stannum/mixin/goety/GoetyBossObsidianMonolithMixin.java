package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.entities.neutral.AbstractObsidianMonolith;
import com.Polarice3.Goety.common.entities.neutral.Owned;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Collections;
import java.util.List;
import java.util.function.Predicate;

@Mixin(value = AbstractObsidianMonolith.class, remap = false)
public abstract class GoetyBossObsidianMonolithMixin {

    @SuppressWarnings({"rawtypes", "unchecked"})
    @Redirect(
            method = "m_8107_",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;m_6443_(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;"))
    private List stannum$throttleAiStepMinionCount(
            Level level,
            Class entityClass,
            AABB box,
            Predicate predicate) {
        if (entityClass == Owned.class) {
            Entity self = (Entity) (Object) this;
            // Upstream (and RevelationFix's time /= 2) only reads this count when tickCount % time == 0
            // where time is always a multiple of 20 (160/80/40, or 80/40/20).
            if (level.f_46443_ || self.f_19797_ % 20 != 0) {
                return Collections.emptyList();
            }
        }
        return level.m_6443_(entityClass, box, predicate);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    @Redirect(
            method = "ownerlessBehavior",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;m_6443_(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;"))
    private List stannum$throttleMaverickCount(
            Level level,
            Class entityClass,
            AABB box,
            Predicate predicate) {
        if (entityClass == LivingEntity.class) {
            Entity self = (Entity) (Object) this;
            // Maverick count `i` is only checked inside `if (this.tickCount % time == 0)` (time = 160/80/40).
            if (self.f_19797_ % 40 != 0) {
                return Collections.emptyList();
            }
        }
        return level.m_6443_(entityClass, box, predicate);
    }
}
