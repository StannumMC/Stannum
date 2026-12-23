package io.github.stannummc.stannum.compat.goety.entity;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class GoetyUuidLookup {
    private GoetyUuidLookup() {
    }

    public static Optional<ServerPlayer> resolvePlayerGlobal(UUID uuid) {
        if (uuid == null) {
            return Optional.empty();
        }
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server != null && server.isSameThread()) {
            PlayerList playerList = server.getPlayerList();
            if (playerList != null) {
                return Optional.ofNullable(playerList.getPlayer(uuid));
            }
        }
        return Optional.empty();
    }

    public static Player resolveServerPlayer(MinecraftServer server, UUID uuid) {
        if (uuid == null) {
            return null;
        }
        if (server != null && server.isSameThread()) {
            PlayerList playerList = server.getPlayerList();
            return playerList != null ? playerList.getPlayer(uuid) : null;
        }
        if (FMLEnvironment.dist == Dist.CLIENT) {
            return ClientBridge.findClientPlayer(uuid);
        }
        return null;
    }

    public static Optional<? extends Entity> resolveEntityGlobal(UUID uuid) {
        return resolveEntityGlobal(ServerLifecycleHooks.getCurrentServer(), uuid);
    }

    public static Optional<? extends Entity> resolveEntityGlobal(MinecraftServer server, UUID uuid) {
        if (uuid == null) {
            return Optional.empty();
        }
        if (server != null && server.isSameThread()) {
            Entity found = resolveOnServerThread(server, null, uuid);
            return Optional.ofNullable(found);
        }
        if (FMLEnvironment.dist == Dist.CLIENT) {
            return Optional.ofNullable(ClientBridge.findClientEntity(uuid));
        }
        return Optional.empty();
    }

    public static Entity resolveEntity(Level level, UUID uuid) {
        if (level == null || uuid == null) {
            return null;
        }
        if (level.isClientSide) {
            Player player = level.getPlayerByUUID(uuid);
            if (player != null) {
                return player;
            }
            if (FMLEnvironment.dist == Dist.CLIENT) {
                return ClientBridge.findInClientLevel(level, uuid);
            }
            return null;
        }
        if (level instanceof ServerLevel serverLevel) {
            MinecraftServer server = serverLevel.getServer();
            if (server == null || !server.isSameThread()) {
                return null;
            }
            return resolveOnServerThread(server, serverLevel, uuid);
        }
        return resolveEntity(level.getServer(), uuid);
    }

    public static Entity resolveEntity(MinecraftServer server, UUID uuid) {
        if (uuid == null) {
            return null;
        }
        if (server != null && server.isSameThread()) {
            return resolveOnServerThread(server, null, uuid);
        }
        if (FMLEnvironment.dist == Dist.CLIENT) {
            return ClientBridge.findClientEntity(uuid);
        }
        return null;
    }

    public static LivingEntity resolveLivingEntity(Level level, UUID uuid) {
        Entity entity = resolveEntity(level, uuid);
        return entity instanceof LivingEntity living ? living : null;
    }

    public static LivingEntity resolveLivingEntity(MinecraftServer server, UUID uuid) {
        Entity entity = resolveEntity(server, uuid);
        return entity instanceof LivingEntity living ? living : null;
    }

    private static Entity resolveOnServerThread(MinecraftServer server, ServerLevel preferredLevel, UUID uuid) {
        PlayerList playerList = server.getPlayerList();
        if (playerList != null) {
            ServerPlayer player = playerList.getPlayer(uuid);
            if (player != null) {
                return player;
            }
        }
        if (preferredLevel != null) {
            Entity local = preferredLevel.getEntity(uuid);
            if (local != null) {
                return local;
            }
        }
        for (ServerLevel other : server.getAllLevels()) {
            if (other != preferredLevel) {
                Entity found = other.getEntity(uuid);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    public static boolean isCachedOwnerValid(
            Entity self,
            UUID currentUuid,
            UUID cachedUuid,
            int cachedTick,
            WeakReference<LivingEntity> cachedRef) {
        if (currentUuid == null || !currentUuid.equals(cachedUuid)) {
            return false;
        }
        int age = self.tickCount - cachedTick;
        if (age < 0) {
            return false;
        }
        if (cachedRef == null) {
            // Negative cache (offline/unloaded owner) is only valid within the exact same entity tick.
            return age == 0;
        }
        if (age > 4) {
            return false;
        }
        LivingEntity owner = cachedRef.get();
        return owner != null
                && !owner.isRemoved()
                && owner.isAlive()
                && owner.level() == self.level();
    }

    private static final class ClientBridge {
        static Player findClientPlayer(UUID uuid) {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || !mc.isSameThread()) {
                return null;
            }
            ClientLevel level = mc.level;
            return level != null ? level.getPlayerByUUID(uuid) : null;
        }

        static Entity findClientEntity(UUID uuid) {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || !mc.isSameThread()) {
                return null;
            }
            ClientLevel level = mc.level;
            if (level == null) {
                return null;
            }
            Player player = level.getPlayerByUUID(uuid);
            if (player != null) {
                return player;
            }
            return scanClientEntities(level, uuid);
        }

        static Entity findInClientLevel(Level level, UUID uuid) {
            if (!(level instanceof ClientLevel clientLevel)) {
                return null;
            }
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || !mc.isSameThread()) {
                return null;
            }
            return scanClientEntities(clientLevel, uuid);
        }

        private static Entity scanClientEntities(ClientLevel clientLevel, UUID uuid) {
            for (Entity entity : clientLevel.entitiesForRendering()) {
                if (entity != null && uuid.equals(entity.getUUID())) {
                    return entity;
                }
            }
            return null;
        }
    }
}
