package io.github.stannummc.stannum.client;

import io.github.stannummc.stannum.Stannum;
import io.github.stannummc.stannum.compat.oculus.FeedbackReuse;
import io.github.stannummc.stannum.engine.StannumMixinEngine;
import net.minecraftforge.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

public final class RenderWarmup {
    private static final String SOLVER = "de.odysseus.ithaka.digraph.util.fas.";
    private static final String TREE = "it.unimi.dsi.fastutil.objects.Object2IntAVLTreeMap";

    private RenderWarmup() {}

    public static void register(StannumMixinEngine.Evaluation engine) {
        boolean ordering = engine.containsMixin("RenderOrderMixin") && engine.containsMixin("KnownFeedbackConsumerMixin");
        boolean champions = engine.containsMixin("ChampionHudProfilerMixin");
        boolean armor = engine.containsMixin("ArmorTexturePathMixin");
        if (!ordering && !champions && !armor) return;
        FMLJavaModLoadingContext.get().getModEventBus().addListener((FMLLoadCompleteEvent event) ->
                event.enqueueWork(() -> {
                    if (ordering) prepareGraph();
                    if (Boolean.parseBoolean(System.getProperty("stannum.entityRenderWarmup", "true"))) {
                        if (armor) link("net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer$1");
                        if (champions) link("top.theillusivec4.champions.client.util.HUDHelper");
                    }
                }));
    }

    private static void prepareGraph() {
        try {
            if (Boolean.parseBoolean(System.getProperty("stannum.renderGraphWarmup", "true"))) {
                linkGraph();
                Stannum.LOGGER.debug("Prepared render graph classes");
            }
            if (Boolean.parseBoolean(System.getProperty("stannum.reuseFeedback", "true"))
                    && StannumMixinEngine.summary().containsMixin("DefaultGraphFactoryMixin")
                    && FeedbackReuse.enable()) {
                Stannum.LOGGER.debug("Enabled render feedback reuse");
            }
        } catch (ReflectiveOperationException | java.io.IOException | LinkageError | SecurityException unavailable) {
            Stannum.LOGGER.debug("Skipping optional render graph warmup", unavailable);
        }
    }

    private static void linkGraph() throws ClassNotFoundException {
        ClassLoader loader = RenderWarmup.class.getClassLoader();
        // Resolve the first cycle's helper classes without initializing them or solving a dummy graph.
        for (String name : new String[]{SOLVER + "AbstractFeedbackArcSetProvider$FeedbackTask",
                SOLVER + "SimpleFeedbackArcSetProvider$1", SOLVER + "SimpleFeedbackArcSetProvider$1$1",
                TREE, TREE + "$Entry", TREE + "$KeySet", TREE + "$TreeIterator", TREE + "$KeyIterator"}) {
            Class.forName(name, false, loader).getDeclaredConstructors();
        }
    }

    private static void link(String name) {
        try {
            Class.forName(name, false, RenderWarmup.class.getClassLoader()).getDeclaredConstructors();
        } catch (ClassNotFoundException | LinkageError | SecurityException unavailable) {
            Stannum.LOGGER.debug("Skipping optional render class {}", name, unavailable);
        }
    }
}
