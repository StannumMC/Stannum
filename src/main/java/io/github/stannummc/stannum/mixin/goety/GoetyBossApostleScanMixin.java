package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.entities.boss.Apostle;
import io.github.stannummc.stannum.compat.goety.entity.GoetyServantHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.List;
import java.util.function.Predicate;

@Mixin(value = Apostle.class, remap = false)
public abstract class GoetyBossApostleScanMixin {

    @Unique
    private byte stannum$lastMonolithPowerEvent;

    @Unique
    private int stannum$lastMonolithPowerTick = Integer.MIN_VALUE;

    @SuppressWarnings({"rawtypes", "unchecked"})
    @Redirect(
            method = "m_8107_",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;m_45976_(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"))
    private List stannum$redirectAiStepLivingScan(Level level, Class entityClass, AABB box) {
        return GoetyServantHelper.apostleLivingScan((Apostle) (Object) this, level, entityClass, box);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    @Redirect(
            method = "m_8107_",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;m_6443_(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;"))
    private List stannum$redirectAiStepFilteredScan(
            Level level,
            Class entityClass,
            AABB box,
            Predicate predicate) {
        return GoetyServantHelper.apostleFilteredScan((Apostle) (Object) this, level, entityClass, box, predicate);
    }

    @Redirect(
            method = "m_8107_",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;m_7605_(Lnet/minecraft/world/entity/Entity;B)V"))
    private void stannum$dedupMonolithPowerSync(Level level, Entity entity, byte state) {
        if (state != (byte) 101 && state != (byte) 102) {
            level.m_7605_(entity, state);
            return;
        }
        int tick = ((Entity) (Object) this).f_19797_;
        if (GoetyServantHelper.shouldBroadcastBinaryState(
                tick,
                state,
                this.stannum$lastMonolithPowerEvent,
                this.stannum$lastMonolithPowerTick)) {
            this.stannum$lastMonolithPowerEvent = state;
            this.stannum$lastMonolithPowerTick = tick;
            level.m_7605_(entity, state);
        }
    }
}
