package io.github.stannummc.stannum.mixin.goetycataclysm;

import com.Polarice3.Goety.common.entities.ally.Summoned;
import com.Polarice3.goety_cataclysm.common.entities.ally.IABossSummon;
import com.Polarice3.goety_cataclysm.common.entities.ally.golem.NetheriteMonstrosityServant;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Deduplicates {@code broadcastEntityEvent(this, (byte) 6 / 7)} in
 * {@link NetheriteMonstrosityServant#m_8119_()} so idle monstrosities send 0 redundant entity-event
 * packets per tick instead of 20/sec to all tracking players, while resending immediately on state
 * transitions and periodically (every 32 ticks) only during active attacks for late trackers.
 */
@Mixin(value = NetheriteMonstrosityServant.class, remap = false)
public abstract class GoetyCataclysmMonstrosityPacketMixin extends IABossSummon {
    @Unique
    private byte stannum$lastBroadcastClientStopEvent;

    protected GoetyCataclysmMonstrosityPacketMixin(EntityType<? extends Summoned> entity, Level world) {
        super(entity, world);
    }

    @Redirect(
            method = "m_8119_()V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;m_7605_(Lnet/minecraft/world/entity/Entity;B)V"
            )
    )
    private void stannum$deduplicateClientStopBroadcast(Level level, Entity entity, byte eventId) {
        if ((eventId == 6 || eventId == 7) && entity == (Object) this) {
            if (eventId == this.stannum$lastBroadcastClientStopEvent
                    && !(eventId == 6 && (this.f_19797_ & 31) == 0)) {
                return;
            }
            this.stannum$lastBroadcastClientStopEvent = eventId;
        }
        level.m_7605_(entity, eventId);
    }
}
