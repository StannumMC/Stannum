package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.entities.ally.golem.RedstoneMonstrosity;
import com.Polarice3.Goety.common.entities.ally.undead.GraveGolem;
import com.Polarice3.Goety.common.entities.hostile.illagers.HostileRedstoneMonstrosity;
import io.github.stannummc.stannum.compat.goety.entity.GoetyServantHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = {GraveGolem.class, RedstoneMonstrosity.class, HostileRedstoneMonstrosity.class}, remap = false)
public abstract class GoetyBossGolemSyncMixin {

    @Unique
    private byte stannum$lastSyncEvent;

    @Unique
    private int stannum$lastSyncTick = Integer.MIN_VALUE;

    @Redirect(
            method = "m_8119_",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;m_7605_(Lnet/minecraft/world/entity/Entity;B)V"))
    private void stannum$dedupGolemBinaryState(Level level, Entity entity, byte state) {
        // Only deduplicate persistent binary state flags:
        // - GraveGolem: 19 (hasInventory=true) / 24 (hasInventory=false). Keep 14/15 untouched so getGlow stays 1.0F!
        // - RedstoneMonstrosity / HostileRedstoneMonstrosity: 6 (clientStop=true) / 7 (clientStop=false). Keep 5 untouched!
        if (state != (byte) 6 && state != (byte) 7 && state != (byte) 19 && state != (byte) 24) {
            level.m_7605_(entity, state);
            return;
        }
        int tick = ((Entity) (Object) this).f_19797_;
        if (GoetyServantHelper.shouldBroadcastBinaryState(
                tick,
                state,
                this.stannum$lastSyncEvent,
                this.stannum$lastSyncTick)) {
            this.stannum$lastSyncEvent = state;
            this.stannum$lastSyncTick = tick;
            level.m_7605_(entity, state);
        }
    }
}
