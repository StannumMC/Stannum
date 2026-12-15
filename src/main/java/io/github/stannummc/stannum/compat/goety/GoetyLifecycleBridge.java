package io.github.stannummc.stannum.compat.goety;

import io.github.stannummc.stannum.compat.goety.addons.GoetyCataclysmCompat;
import io.github.stannummc.stannum.compat.goety.addons.GoetyDarGuiCompat;
import io.github.stannummc.stannum.compat.goety.addons.RevelationFixCompat;
import io.github.stannummc.stannum.compat.goety.addons.RevelationRenderTypeCache;
import io.github.stannummc.stannum.compat.goety.common.GoetyLevelCleanup;
import io.github.stannummc.stannum.compat.goety.entity.GoetyOwnerCrownCache;
import io.github.stannummc.stannum.compat.goety.render.GoetyEntityRenderTracker;
import io.github.stannummc.stannum.compat.goety.render.GoetyModelCache;
import io.github.stannummc.stannum.engine.StannumMixinEngine;
import io.github.stannummc.stannum.engine.ModDetector;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;

/**
 * Classloading-safe lifecycle bridge for the Goety mod family.
 *
 * <p>Each optional target mod's compat helpers live behind an isolated lazy static holder class so
 * uninstalled mods never trigger classloading of optional mod types on {@link LevelEvent.Unload},
 * {@link FMLLoadCompleteEvent}, or client resource reloads ({@code F3+T}).
 */
public final class GoetyLifecycleBridge {
    private static volatile boolean goetyActive;
    private static volatile boolean revelationCacheActive;
    private static volatile boolean goetyCataclysmActive;
    private static volatile boolean goetyDarGuiActive;

    private GoetyLifecycleBridge() {}

    public static void register(StannumMixinEngine.Evaluation engine) {
        if (engine == null) {
            return;
        }
        boolean hasGoety = isDetected(engine, "goety");
        boolean hasGoetyRevelation = isDetected(engine, "goety_revelation");
        boolean hasRevelationFix = isDetected(engine, "revelationfix");
        boolean hasGoetyCataclysm = isDetected(engine, "goety_cataclysm");
        boolean hasGoetyDarGui = isDetected(engine, "goetydargui");

        goetyActive = hasGoety;
        revelationCacheActive = hasGoetyRevelation && hasRevelationFix;
        goetyCataclysmActive = hasGoety && hasGoetyCataclysm;
        goetyDarGuiActive = hasGoety && hasGoetyDarGui;

        MinecraftForge.EVENT_BUS.addListener(GoetyLevelCleanup::onLevelUnload);

        if (hasGoety) {
            GoetyEntityHolder.register(engine);
            if (FMLEnvironment.dist == Dist.CLIENT) {
                GoetyRenderHolder.register(engine);
            }
        }
        if (hasRevelationFix) {
            RevelationFixHolder.register();
        }
        if (FMLEnvironment.dist == Dist.CLIENT && revelationCacheActive) {
            RevelationCacheHolder.register();
        }
    }

    public static void onResourceReload() {
        if (goetyActive) {
            GoetyRenderHolder.invalidateModels();
        }
        if (revelationCacheActive) {
            RevelationCacheHolder.clear();
        }
        if (goetyCataclysmActive) {
            GoetyCataclysmHolder.clear();
        }
        if (goetyDarGuiActive) {
            GoetyDarGuiHolder.clear();
        }
    }

    private static boolean isDetected(StannumMixinEngine.Evaluation engine, String modId) {
        ModDetector.Detection det = engine.modDetections().get(modId);
        return det != null && det.present();
    }

    private static final class GoetyEntityHolder {
        static void register(StannumMixinEngine.Evaluation engine) {
            if (engine.containsMixin("GoetyFinderCuriosMixin")) {
                MinecraftForge.EVENT_BUS.addListener(GoetyOwnerCrownCache::onLevelUnload);
            }
        }
    }

    private static final class GoetyRenderHolder {
        static void register(StannumMixinEngine.Evaluation engine) {
            if (engine.containsMixin("GoetyClientEntityTrackerMixin")
                    || engine.containsMixin("GoetyRenderBrewCauldronMixin")
                    || engine.containsMixin("GoetyParticleLightningMixin")
                    || engine.containsMixin("GoetyClientEventsMixin")) {
                MinecraftForge.EVENT_BUS.addListener(GoetyEntityRenderTracker::onLevelUnload);
            }
        }

        static void invalidateModels() {
            GoetyModelCache.invalidate();
        }
    }

    private static final class RevelationFixHolder {
        static void register() {
            try {
                FMLJavaModLoadingContext.get().getModEventBus().addListener(
                        (FMLLoadCompleteEvent event) ->
                                event.enqueueWork(RevelationFixCompat::unregisterSupersededGoetyRevelationListeners));
            } catch (Throwable ignored) {
            }
        }
    }

    private static final class RevelationCacheHolder {
        static void register() {
            MinecraftForge.EVENT_BUS.addListener((LevelEvent.Unload event) -> {
                if (event.getLevel() != null && event.getLevel().m_5776_()) {
                    RevelationRenderTypeCache.clearAll();
                }
            });
        }

        static void clear() {
            RevelationRenderTypeCache.clearAll();
        }
    }

    private static final class GoetyCataclysmHolder {
        static void clear() {
            GoetyCataclysmCompat.clearRenderCaches();
        }
    }

    private static final class GoetyDarGuiHolder {
        static void clear() {
            GoetyDarGuiCompat.clearRenderCaches();
        }
    }
}
