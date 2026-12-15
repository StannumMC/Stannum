package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.utils.EntityFinder;
import io.github.stannummc.stannum.compat.goety.entity.GoetyUuidLookup;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;
import java.util.UUID;

@Mixin(value = EntityFinder.class, remap = false)
public abstract class GoetyFinderEntityUuidMixin {

    @Inject(method = "getPlayerByUuiDGlobal", at = @At("HEAD"), cancellable = true)
    private static void stannum$fastPlayerGlobal(
            UUID uuid,
            CallbackInfoReturnable<Optional<ServerPlayer>> cir) {
        cir.setReturnValue(GoetyUuidLookup.resolvePlayerGlobal(uuid));
    }

    @Inject(
            method = "getServerPlayersByUuiD(Lnet/minecraft/server/MinecraftServer;Ljava/util/UUID;)Lnet/minecraft/world/entity/player/Player;",
            at = @At("HEAD"),
            cancellable = true)
    private static void stannum$fastServerPlayer(
            MinecraftServer server,
            UUID uuid,
            CallbackInfoReturnable<Player> cir) {
        cir.setReturnValue(GoetyUuidLookup.resolveServerPlayer(server, uuid));
    }

    @Inject(
            method = "getEntityByUuiDGlobal(Ljava/util/UUID;)Ljava/util/Optional;",
            at = @At("HEAD"),
            cancellable = true)
    private static void stannum$fastEntityGlobal(
            UUID uuid,
            CallbackInfoReturnable<Optional<? extends Entity>> cir) {
        cir.setReturnValue(GoetyUuidLookup.resolveEntityGlobal(uuid));
    }

    @Inject(
            method = "getEntityByUuiDGlobal(Lnet/minecraft/server/MinecraftServer;Ljava/util/UUID;)Ljava/util/Optional;",
            at = @At("HEAD"),
            cancellable = true)
    private static void stannum$fastEntityGlobalServer(
            MinecraftServer server,
            UUID uuid,
            CallbackInfoReturnable<Optional<? extends Entity>> cir) {
        cir.setReturnValue(GoetyUuidLookup.resolveEntityGlobal(server, uuid));
    }

    @Inject(
            method = "getEntityByUuiD(Lnet/minecraft/world/level/Level;Ljava/util/UUID;)Lnet/minecraft/world/entity/Entity;",
            at = @At("HEAD"),
            cancellable = true)
    private static void stannum$fastEntityLevel(
            Level level,
            UUID uuid,
            CallbackInfoReturnable<Entity> cir) {
        cir.setReturnValue(GoetyUuidLookup.resolveEntity(level, uuid));
    }

    @Inject(
            method = "getEntityByUuiD(Lnet/minecraft/server/MinecraftServer;Ljava/util/UUID;)Lnet/minecraft/world/entity/Entity;",
            at = @At("HEAD"),
            cancellable = true)
    private static void stannum$fastEntityServer(
            MinecraftServer server,
            UUID uuid,
            CallbackInfoReturnable<Entity> cir) {
        cir.setReturnValue(GoetyUuidLookup.resolveEntity(server, uuid));
    }

    @Inject(
            method = "getLivingEntityByUuiD(Lnet/minecraft/world/level/Level;Ljava/util/UUID;)Lnet/minecraft/world/entity/LivingEntity;",
            at = @At("HEAD"),
            cancellable = true)
    private static void stannum$fastLivingLevel(
            Level level,
            UUID uuid,
            CallbackInfoReturnable<LivingEntity> cir) {
        cir.setReturnValue(GoetyUuidLookup.resolveLivingEntity(level, uuid));
    }

    @Inject(
            method = "getLivingEntityByUuiD(Lnet/minecraft/server/MinecraftServer;Ljava/util/UUID;)Lnet/minecraft/world/entity/LivingEntity;",
            at = @At("HEAD"),
            cancellable = true)
    private static void stannum$fastLivingServer(
            MinecraftServer server,
            UUID uuid,
            CallbackInfoReturnable<LivingEntity> cir) {
        cir.setReturnValue(GoetyUuidLookup.resolveLivingEntity(server, uuid));
    }
}
