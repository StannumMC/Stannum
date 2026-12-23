package io.github.stannummc.stannum;

import io.github.stannummc.stannum.compat.BatchNoiseCompat;
import io.github.stannummc.stannum.compat.goety.common.GoetyLevelCleanup;
import io.github.stannummc.stannum.compat.goety.entity.GoetyOwnerCrownCache;
import io.github.stannummc.stannum.compat.goety.render.GoetyEntityRenderTracker;
import io.github.stannummc.stannum.compat.goety.render.GoetyRenderFrameCache;
import io.github.stannummc.stannum.compat.superbwarfare.SuperbWarfareCompat;
import io.github.stannummc.stannum.compat.superbwarfare.SuperbWarfareEntityIndex;
import io.github.stannummc.stannum.compat.ShoulderSurfingCompat;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

@Mod("stannum")
public final class Stannum {
    public Stannum() {
        var treasure = ModList.get().getModContainerById("mr_mine_treasure");
        if (treasure.isPresent() && "1.4.6-hf01".equals(treasure.get().getModInfo().getVersion().toString())) {
            io.github.stannummc.stannum.compat.MineTreasureEvents.register();
        }
        NeoForge.EVENT_BUS.addListener(Stannum::onServerStopped);
        if (FMLEnvironment.dist.isClient()) {
            NeoForge.EVENT_BUS.addListener(Stannum::onLevelUnload);
            if (ModList.get().isLoaded("goety")) ClientEvents.register();
        }
    }

    private static final class ClientEvents {
        private static void register() {
            NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Pre event) -> GoetyRenderFrameCache.onRenderTickStart());
            NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Post event) -> GoetyRenderFrameCache.onRenderTickEnd());
        }
    }

    private static void onLevelUnload(LevelEvent.Unload event) {
        var mods = ModList.get();
        if (mods.isLoaded("goety")) {
            GoetyLevelCleanup.onLevelUnload(event);
            GoetyOwnerCrownCache.onLevelUnload(event);
            GoetyEntityRenderTracker.onLevelUnload(event);
            if (event.getLevel().isClientSide()) GoetyRenderFrameCache.clearAll();
        }
        if (mods.isLoaded("cataclysm") && event.getLevel().isClientSide()) {
            io.github.stannummc.stannum.compat.CataclysmCompat.onLevelUnload(event);
        }
        if (mods.isLoaded("superbwarfare")) {
            SuperbWarfareEntityIndex.onLevelUnload(event);
            if (event.getLevel() instanceof Level level && level.isClientSide) SuperbWarfareCompat.clearLevel(level);
        }
        if (event.getLevel().isClientSide() && mods.isLoaded("shouldersurfing")) ShoulderSurfingCompat.resetCaches();
    }

    private static void onServerStopped(ServerStoppedEvent event) {
        BatchNoiseCompat.clearCaches();
    }
}
