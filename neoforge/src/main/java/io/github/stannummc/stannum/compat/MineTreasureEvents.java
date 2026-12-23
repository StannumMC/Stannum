package io.github.stannummc.stannum.compat;

import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.bus.api.EventPriority;
import net.minecraft.server.level.ServerLevel;

public final class MineTreasureEvents {
    static final String LOOTR_BARREL = "noobanidus.mods.lootr.common.block.LootrBarrelBlock";
    static final boolean REQUIRE_REGISTRATION = true;

    private MineTreasureEvents() {}

    public static void register() {
        if (Boolean.parseBoolean(System.getProperty("stannum.mod.mr_mine_treasure", "true"))
                && Boolean.parseBoolean(System.getProperty("stannum.module.mr_mine_treasure", "true"))
                && Boolean.parseBoolean(System.getProperty("stannum.mod.minetreasure", "true"))) {
            MineTreasureCleanup.register();
        }
    }

    static void listen() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, MineTreasureEvents::onServerTick);
        NeoForge.EVENT_BUS.addListener(MineTreasureEvents::onEntityJoin);
        NeoForge.EVENT_BUS.addListener(MineTreasureEvents::onEntityLeave);
        NeoForge.EVENT_BUS.addListener(MineTreasureEvents::onLevelUnload);
        NeoForge.EVENT_BUS.addListener(MineTreasureEvents::onServerStopped);
    }

    static void onServerTick(ServerTickEvent.Post event) {
        MineTreasureCleanup.onServerTick(event.getServer());
    }

    static void onEntityJoin(EntityJoinLevelEvent event) {
        MineTreasureCleanup.onEntityJoin(event.getLevel(), event.getEntity());
    }

    static void onEntityLeave(EntityLeaveLevelEvent event) {
        MineTreasureCleanup.onEntityLeave(event.getLevel(), event.getEntity());
    }

    static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) MineTreasureCleanup.onLevelUnload(level);
    }

    static void onServerStopped(ServerStoppedEvent event) {
        MineTreasureCleanup.onServerStopped();
    }
}
