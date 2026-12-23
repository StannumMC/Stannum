package io.github.stannummc.stannum.compat;

import io.github.stannummc.stannum.engine.StannumMixinEngine;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraft.server.level.ServerLevel;

public final class MineTreasureEvents {
    static final String LOOTR_BARREL = "noobanidus.mods.lootr.block.LootrBarrelBlock";
    static final boolean REQUIRE_REGISTRATION = false;

    private MineTreasureEvents() {}

    public static void register(StannumMixinEngine.Evaluation engine) {
        if (engine != null && (engine.containsMixin("MineTreasureBarrelRemoveMixin")
                || engine.containsMixin("MineTreasureLootrBarrelRemoveMixin"))) {
            MineTreasureCleanup.register();
        }
    }

    static void listen() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, MineTreasureEvents::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(MineTreasureEvents::onEntityJoin);
        MinecraftForge.EVENT_BUS.addListener(MineTreasureEvents::onEntityLeave);
        MinecraftForge.EVENT_BUS.addListener(MineTreasureEvents::onLevelUnload);
        MinecraftForge.EVENT_BUS.addListener(MineTreasureEvents::onServerStopped);
    }

    static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) MineTreasureCleanup.onServerTick(event.getServer());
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
