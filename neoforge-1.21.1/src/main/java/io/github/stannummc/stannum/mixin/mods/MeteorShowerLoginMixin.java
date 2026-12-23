package io.github.stannummc.stannum.mixin.mods;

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

    @Inject(method = "lambda$onPlayerLoggedIn$0(Lnet/minecraft/server/level/ServerPlayer;)V",
            at = @At("HEAD"), cancellable = true, require = 0)
    private static void stannum$deferLoginSync(ServerPlayer player, CallbackInfo callback) {
        MinecraftServer server = player.getServer();
        if (server == null) return;
        UUID playerId = player.getUUID();
        var connection = player.connection;
        CompletableFuture.delayedExecutor(1, TimeUnit.SECONDS, server).execute(() -> {
            ServerPlayer current = server.getPlayerList().getPlayer(playerId);
            if (current != null && current.connection == connection) {
                syncStarsToPlayer(current);
            }
        });
        callback.cancel();
    }
}
