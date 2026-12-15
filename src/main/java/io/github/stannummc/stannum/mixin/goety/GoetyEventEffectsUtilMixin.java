package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.utils.EffectsUtil;
import io.github.stannummc.stannum.compat.goety.common.GoetyCommonCompat;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(value = EffectsUtil.class, remap = false)
public abstract class GoetyEventEffectsUtilMixin {

    @Inject(
            method = "canAffectLich(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/level/Level;)Z",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void stannum$cachedDummySkeletonLichCheck(
            MobEffectInstance effectInstance,
            Level world,
            CallbackInfoReturnable<Boolean> cir
    ) {
        cir.setReturnValue(GoetyCommonCompat.canAffectLichCached(effectInstance, world));
    }

    @Inject(
            method = "addEffectToAllAround(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;DLnet/minecraft/world/effect/MobEffectInstance;I)Ljava/util/List;",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void stannum$boundedAddEffectToAllAround(
            ServerLevel level,
            Entity entity,
            Vec3 pos,
            double radius,
            MobEffectInstance instance,
            int margin,
            CallbackInfoReturnable<List<LivingEntity>> cir
    ) {
        cir.setReturnValue(GoetyCommonCompat.addEffectToAllAroundBounded(level, entity, pos, radius, instance, margin));
    }
}
