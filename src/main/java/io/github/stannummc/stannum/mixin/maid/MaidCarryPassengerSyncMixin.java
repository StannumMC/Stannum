package io.github.stannummc.stannum.mixin.maid;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Slice;

import java.util.List;
import java.util.function.Consumer;

@Mixin(value = ServerEntity.class, remap = false)
abstract class MaidCarryPassengerSyncMixin {
    @Shadow @Final private Entity f_8510_;
    @Shadow private List<Entity> f_8523_;

    @Redirect(method = "m_8533_()V", at = @At(value = "INVOKE",
            target = "Ljava/util/function/Consumer;accept(Ljava/lang/Object;)V", ordinal = 0),
            slice = @Slice(from = @At(value = "INVOKE",
                    target = "Lnet/minecraft/network/protocol/game/ClientboundSetPassengersPacket;<init>(Lnet/minecraft/world/entity/Entity;)V")),
            require = 0)
    private void stannum$syncCarriedMaid(Consumer<Object> watchers, Object packet) {
        watchers.accept(packet);
        if (packet instanceof ClientboundSetPassengersPacket passengers && f_8510_ instanceof ServerPlayer carrier
                && (stannum$containsMaid(carrier.m_20197_()) || stannum$containsMaid(f_8523_))) {
            // The entity tracker's broadcast reaches other players watching the carrier.
            carrier.f_8906_.m_9829_(passengers);
        }
    }

    @Unique
    private static boolean stannum$containsMaid(List<Entity> passengers) {
        for (Entity passenger : passengers) {
            if (passenger instanceof EntityMaid) return true;
        }
        return false;
    }
}
