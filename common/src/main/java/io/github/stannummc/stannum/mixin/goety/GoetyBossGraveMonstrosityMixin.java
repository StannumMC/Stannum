package io.github.stannummc.stannum.mixin.goety;

import io.github.stannummc.stannum.compat.goety.entity.GoetyServantHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Collections;
import java.util.List;
import java.util.function.Predicate;

@Pseudo
@Mixin(targets = "com.Polarice3.Goety.common.entities.ally.undead.GraveMonstrosity", remap = false)
public abstract class GoetyBossGraveMonstrosityMixin {

    @Unique
    private byte stannum$lastStopEvent;

    @Unique
    private int stannum$lastStopTick = Integer.MIN_VALUE;

    @Redirect(
            method = "m_8119_",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;m_7605_(Lnet/minecraft/world/entity/Entity;B)V"))
    private void stannum$dedupGraveMonstrosityStopSync(Level level, Entity entity, byte state) {
        if (state != (byte) 6 && state != (byte) 7) {
            level.m_7605_(entity, state);
            return;
        }
        int tick = ((Entity) (Object) this).f_19797_;
        if (GoetyServantHelper.shouldBroadcastBinaryState(
                tick,
                state,
                this.stannum$lastStopEvent,
                this.stannum$lastStopTick)) {
            this.stannum$lastStopEvent = state;
            this.stannum$lastStopTick = tick;
            level.m_7605_(entity, state);
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    @Redirect(
            method = "m_8119_",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;m_6443_(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;"))
    private List stannum$throttleSunscreenAura(
            Level level,
            Class entityClass,
            AABB box,
            Predicate predicate) {
        if (entityClass == LivingEntity.class) {
            Entity self = (Entity) (Object) this;
            // Sunscreen duration is 20 ticks; refreshing every 10 ticks keeps >=10 ticks continuously!
            if (Math.floorMod(self.m_19879_() + self.f_19797_, 10) != 0) {
                return Collections.emptyList();
            }
        }
        return level.m_6443_(entityClass, box, predicate);
    }
}
