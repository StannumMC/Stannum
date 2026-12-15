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
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.server.ServerLifecycleHooks;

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
        if (server != null && server.m_18695_()) {
            PlayerList playerList = server.m_6846_();
            if (playerList != null) {
                return Optional.ofNullable(playerList.m_11259_(uuid));
            }
        }
        return Optional.empty();
    }

    public static Player resolveServerPlayer(MinecraftServer server, UUID uuid) {
        if (uuid == null) {
            return null;
        }
        if (server != null && server.m_18695_()) {
            PlayerList playerList = server.m_6846_();
            return playerList != null ? playerList.m_11259_(uuid) : null;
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
        if (server != null && server.m_18695_()) {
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
        if (level.f_46443_) {
            Player player = level.m_46003_(uuid);
            if (player != null) {
                return player;
            }
            if (FMLEnvironment.dist == Dist.CLIENT) {
                return ClientBridge.findInClientLevel(level, uuid);
            }
            return null;
        }
        if (level instanceof ServerLevel serverLevel) {
            MinecraftServer server = serverLevel.m_7654_();
            if (server == null || !server.m_18695_()) {
                return null;
            }
            return resolveOnServerThread(server, serverLevel, uuid);
        }
        return resolveEntity(level.m_7654_(), uuid);
    }

    public static Entity resolveEntity(MinecraftServer server, UUID uuid) {
        if (uuid == null) {
            return null;
        }
        if (server != null && server.m_18695_()) {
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
        PlayerList playerList = server.m_6846_();
        if (playerList != null) {
            ServerPlayer player = playerList.m_11259_(uuid);
            if (player != null) {
                return player;
            }
        }
        if (preferredLevel != null) {
            Entity local = preferredLevel.m_8791_(uuid);
            if (local != null) {
                return local;
            }
        }
        for (ServerLevel other : server.m_129785_()) {
            if (other != preferredLevel) {
                Entity found = other.m_8791_(uuid);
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
        int age = self.f_19797_ - cachedTick;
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
                && !owner.m_213877_()
                && owner.m_6084_()
                && owner.m_9236_() == self.m_9236_();
    }

    private static final class ClientBridge {
        static Player findClientPlayer(UUID uuid) {
            Minecraft mc = Minecraft.m_91087_();
            if (mc == null || !mc.m_18695_()) {
                return null;
            }
            ClientLevel level = mc.f_91073_;
            return level != null ? level.m_46003_(uuid) : null;
        }

        static Entity findClientEntity(UUID uuid) {
            Minecraft mc = Minecraft.m_91087_();
            if (mc == null || !mc.m_18695_()) {
                return null;
            }
            ClientLevel level = mc.f_91073_;
            if (level == null) {
                return null;
            }
            Player player = level.m_46003_(uuid);
            if (player != null) {
                return player;
            }
            return scanClientEntities(level, uuid);
        }

        static Entity findInClientLevel(Level level, UUID uuid) {
            if (!(level instanceof ClientLevel clientLevel)) {
                return null;
            }
            Minecraft mc = Minecraft.m_91087_();
            if (mc == null || !mc.m_18695_()) {
                return null;
            }
            return scanClientEntities(clientLevel, uuid);
        }

        private static Entity scanClientEntities(ClientLevel clientLevel, UUID uuid) {
            for (Entity entity : clientLevel.m_104735_()) {
                if (entity != null && uuid.equals(entity.m_20148_())) {
                    return entity;
                }
            }
            return null;
        }
    }
}
