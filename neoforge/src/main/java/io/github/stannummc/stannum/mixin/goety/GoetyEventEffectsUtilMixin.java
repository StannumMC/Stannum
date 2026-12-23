package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.utils.EffectsUtil;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.ArrayList;
import com.Polarice3.Goety.utils.MobUtil;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.phys.AABB;

@Mixin(value = EffectsUtil.class, remap = false)
public abstract class GoetyEventEffectsUtilMixin {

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
        if (!Double.isFinite(radius) || radius < 0 || radius > 256) return;
        List<LivingEntity> affected = new ArrayList<>();
        var effect = instance.getEffect();
        double padXZ = radius + 4.0D;
        double padY = radius + 6.0D;
        AABB searchBox = new AABB(
                pos.x - padXZ, pos.y - padY, pos.z - padXZ,
                pos.x + padXZ, pos.y + padY, pos.z + padXZ
        );
        List<LivingEntity> candidates = level.getEntitiesOfClass(LivingEntity.class, searchBox, EntitySelector.NO_CREATIVE_OR_SPECTATOR);
        for (int i = 0, size = candidates.size(); i < size; i++) {
            LivingEntity livingEntity = candidates.get(i);
            if (!MobUtil.areAllies(entity, livingEntity) && pos.closerThan(livingEntity.position(), radius)) {
                MobEffectInstance current = livingEntity.getEffect(effect);
                if (current == null
                        || current.getAmplifier() < instance.getAmplifier()
                        || current.endsWithin(margin - 1)) {
                    affected.add(livingEntity);
                }
            }
        }
        for (int i = 0, size = affected.size(); i < size; i++) {
            affected.get(i).addEffect(new MobEffectInstance(instance), entity);
        }
        cir.setReturnValue(affected);
    }
}
