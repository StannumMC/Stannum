package io.github.stannummc.stannum.mixin.meteorshower;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

@Pseudo
@Mixin(targets = "net.exmo.meteor_shower.server.ServerEntityManager", remap = false)
abstract class MeteorShowerLoginMixin {
    @Shadow
    public static void syncStarsToPlayer(ServerPlayer player) {
        throw new AssertionError();
    }

    @Inject(method = "lambda$onPlayerLoggedIn$1(Lnet/minecraft/server/level/ServerPlayer;)V",
            at = @At("HEAD"), cancellable = true, require = 1)
    private static void stannum$deferLoginSync(ServerPlayer player, CallbackInfo callback) {
        MinecraftServer server = player.m_20194_();
        UUID playerId = player.m_20148_();
        var connection = player.f_8906_;
        CompletableFuture.delayedExecutor(1, TimeUnit.SECONDS, server).execute(() -> {
            ServerPlayer current = server.m_6846_().m_11259_(playerId);
            if (current != null && current.f_8906_ == connection) {
                syncStarsToPlayer(current);
            }
        });
        callback.cancel();
    }
}
