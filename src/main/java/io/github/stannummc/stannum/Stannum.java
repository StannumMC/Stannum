package io.github.stannummc.stannum;

import io.github.stannummc.stannum.client.BlockOutlineWarmup;
import io.github.stannummc.stannum.client.CompassHudPass;
import io.github.stannummc.stannum.client.NativeMemoryTrim;
import io.github.stannummc.stannum.client.OptimizationWarningChat;
import io.github.stannummc.stannum.client.PerformanceModeScreen;
import io.github.stannummc.stannum.client.RenderWarmup;
import io.github.stannummc.stannum.compat.CataclysmCompat;
import io.github.stannummc.stannum.compat.MineTreasureCleanup;
import io.github.stannummc.stannum.compat.StoppedServerCaches;
import io.github.stannummc.stannum.compat.goety.GoetyLifecycleBridge;
import io.github.stannummc.stannum.compat.superbwarfare.SuperbWarfareCompat;
import io.github.stannummc.stannum.compat.superbwarfare.SuperbWarfareEntityIndex;
import io.github.stannummc.stannum.config.PerformanceSettings.Profile;
import io.github.stannummc.stannum.config.PerformanceSettings;
import io.github.stannummc.stannum.engine.StannumMixinEngine;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod("stannum")
public final class Stannum {
    public static final Logger LOGGER = LogManager.getLogger("Stannum");

    public Stannum() {
        StannumMixinEngine.Evaluation engine = StannumMixinEngine.summary();
        MineTreasureCleanup.register(engine);
        if (FMLEnvironment.dist == Dist.CLIENT) {
            BlockOutlineWarmup.register();
            RenderWarmup.register(engine);
            if (engine.containsMixin("CitadelServerCacheMixin") || engine.containsMixin("AlexsMobsWorldCacheMixin")
                    || engine.containsMixin("AlexsMobsSpawnerCacheMixin")) {
                MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, StoppedServerCaches::onStopped);
            }
            if (Boolean.parseBoolean(System.getProperty("stannum.trimNativeMemory", "true"))) {
                MinecraftForge.EVENT_BUS.addListener(NativeMemoryTrim::onLogin);
            }
            OptimizationWarningChat.register();
            Profile profile = PerformanceSettings.active();
            if (engine.containsMixin("ExplorersCompassHudMixin") || engine.containsMixin("NaturesCompassHudMixin")) {
                MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, CompassHudPass::onGuiPre);
                MinecraftForge.EVENT_BUS.addListener(CompassHudPass::onGuiPost);
            }
            if (engine.containsMixin("SuperbWarfareEntityTrackerMixin")) {
                MinecraftForge.EVENT_BUS.addListener(SuperbWarfareEntityIndex::onLevelUnload);
            }
            if (engine.containsMixin("SuperbWarfareGeoVehicleRendererMixin")) {
                MinecraftForge.EVENT_BUS.addListener(SuperbWarfareCompat::onLevelUnload);
            }
            if (engine.containsMixin("CataclysmScreenShakeTrackerMixin")
                    || engine.containsMixin("CataclysmVoidRuneMixin")) {
                MinecraftForge.EVENT_BUS.addListener(CataclysmCompat::onLevelUnload);
            }
            GoetyLifecycleBridge.register(engine);
            LOGGER.info("Resource settings: {} (maxHeap={} MiB, cpus={}, regionReserve={}%, audioCache={} MiB, mixins={}/{})",
                    profile.autoDetected() ? "auto" : "override",
                    profile.detectedMaxHeapMiB(),
                    profile.detectedProcessors(),
                    profile.regionReservePercent(),
                    profile.audioCacheMiB(),
                    engine.activeMixinsCount(),
                    engine.totalMixinsCount());
            ModLoadingContext.get().registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class,
                    () -> new ConfigScreenHandler.ConfigScreenFactory(PerformanceModeScreen::new));
        }
    }
}
