package io.github.stannummc.stannum.mixin.xaerominimap;

import io.github.stannummc.stannum.compat.xaero.XaeroRenderRadarCompat;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xaero.hud.minimap.radar.state.RadarStateUpdater;

@Pseudo
@Mixin(value = RadarStateUpdater.class, remap = false)
abstract class XaeroMinimapRadarMixin {
    @Inject(
            method = "update(Lnet/minecraft/client/multiplayer/ClientLevel;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/player/Player;)V",
            at = @At("HEAD"),
            require = 0
    )
    private void stannum$beginRadarTick(ClientLevel world, Entity renderEntity, Player player, CallbackInfo ci) {
        XaeroRenderRadarCompat.beginRadarTick();
    }

    @Inject(
            method = "update(Lnet/minecraft/client/multiplayer/ClientLevel;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/player/Player;)V",
            at = @At("RETURN"),
            require = 0
    )
    private void stannum$endRadarTick(ClientLevel world, Entity renderEntity, Player player, CallbackInfo ci) {
        XaeroRenderRadarCompat.endRadarTick();
    }

    @Redirect(
            method = "isInvisibleTo(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/player/Player;)Z",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/Entity;m_20177_(Lnet/minecraft/world/entity/player/Player;)Z"
            ),
            require = 0
    )
    private boolean stannum$fastEntityInvisibleTo(Entity entity, Player player) {
        return XaeroRenderRadarCompat.isEntityInvisibleToPlayer(entity, player);
    }
}
