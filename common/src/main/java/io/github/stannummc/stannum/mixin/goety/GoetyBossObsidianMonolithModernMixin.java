package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.entities.neutral.AbstractObsidianMonolith;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Collections;
import java.util.List;

@Mixin(value = AbstractObsidianMonolith.class, remap = false)
public abstract class GoetyBossObsidianMonolithModernMixin {

    @Shadow
    public int spawnMiniBossCool;

    @Unique
    private int stannum$cachedNearbyMobCount;

    @Unique
    private int stannum$cachedNearbyMobTick = Integer.MIN_VALUE;

    @SuppressWarnings({"rawtypes", "unchecked"})
    @Redirect(
            method = "ownerlessBehavior",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/level/ServerLevel;m_45971_(Ljava/lang/Class;Lnet/minecraft/world/entity/ai/targeting/TargetingConditions;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"))
    private List stannum$throttleNearbyMobCount(
            ServerLevel serverLevel,
            Class entityClass,
            TargetingConditions conditions,
            LivingEntity source,
            AABB box) {
        int tick = ((Entity) (Object) this).f_19797_;
        boolean miniBossCheckDue = (tick % 20 == 0) && this.spawnMiniBossCool <= 0;
        int age = tick - this.stannum$cachedNearbyMobTick;
        if (!miniBossCheckDue && age >= 0 && age < 10) {
            return Collections.nCopies(this.stannum$cachedNearbyMobCount, null);
        }
        List result = serverLevel.m_45971_(entityClass, conditions, source, box);
        this.stannum$cachedNearbyMobCount = result.size();
        this.stannum$cachedNearbyMobTick = tick;
        return result;
    }
}
