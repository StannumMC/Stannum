package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.entities.hostile.illagers.Minister;
import io.github.stannummc.stannum.compat.goety.entity.GoetyServantHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = Minister.class, remap = false)
public abstract class GoetyBossMinisterSyncMixin {

    @Unique
    private byte stannum$lastAggressiveEvent;

    @Unique
    private int stannum$lastAggressiveTick = Integer.MIN_VALUE;

    @Redirect(
            method = "m_8119_",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/level/ServerLevel;m_7605_(Lnet/minecraft/world/entity/Entity;B)V"))
    private void stannum$dedupMinisterAggressiveSync(ServerLevel serverLevel, Entity entity, byte state) {
        if (state != (byte) 14 && state != (byte) 15) {
            serverLevel.m_7605_(entity, state);
            return;
        }
        int tick = ((Entity) (Object) this).f_19797_;
        if (GoetyServantHelper.shouldBroadcastBinaryState(
                tick,
                state,
                this.stannum$lastAggressiveEvent,
                this.stannum$lastAggressiveTick)) {
            this.stannum$lastAggressiveEvent = state;
            this.stannum$lastAggressiveTick = tick;
            serverLevel.m_7605_(entity, state);
        }
    }
}
