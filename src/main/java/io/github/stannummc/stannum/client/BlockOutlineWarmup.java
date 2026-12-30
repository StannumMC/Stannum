package io.github.stannummc.stannum.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.stannummc.stannum.Stannum;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import io.github.stannummc.stannum.engine.MixinModule;
import io.github.stannummc.stannum.engine.StannumMixinEngine;
import io.github.stannummc.stannum.engine.render.EmfEtfCachePatcher;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraftforge.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

public final class BlockOutlineWarmup {
    private BlockOutlineWarmup() {}

    public static void register() {
        if (!Boolean.parseBoolean(System.getProperty("stannum.blockOutlineWarmup", "true"))
                || !Boolean.parseBoolean(System.getProperty("stannum.module.vanilla_client_core", "true"))) return;
        if (!active("minecraft")) return;
        FMLJavaModLoadingContext.get().getModEventBus().addListener(
                (FMLLoadCompleteEvent event) -> event.enqueueWork(BlockOutlineWarmup::prepare));
    }

    private static boolean active(String id) {
        return StannumMixinEngine.summary().moduleStatuses().get(id) == MixinModule.Status.ACTIVE;
    }

    private static void prepare() {
        if (!RenderSystem.isOnRenderThread()) return;
        if (active("oculus")) prepareOutlineWrapper();
        try {
            // Link the same edge visitors as the block highlight, without a batch or a GPU upload.
            LevelRenderer.m_285900_(new PoseStack(), new DiscardVertices(), Shapes.m_83144_(),
                    0, 0, 0, 0, 0, 0, 0.4F, false);
            Stannum.LOGGER.debug("Prepared block outline geometry");
        } catch (IllegalStateException | IncompatibleClassChangeError unsupported) {
            Stannum.LOGGER.debug("Skipping block outline warmup", unsupported);
        }
    }

    private static void prepareOutlineWrapper() {
        // Resolve the constructor without triggering Iris's static initialization or creating a render type.
        ClassLoader loader = BlockOutlineWarmup.class.getClassLoader();
        String name = EmfEtfCachePatcher.OUTER_WRAPPED_RT;
        BytecodeProbe probe = BytecodeProbe.fromClassLoader(loader);
        if (!EmfEtfCachePatcher.matchesOuterWrapped(probe)
                || probe.hasMethod(name, "<clinit>", "()V")) return;
        try {
            Class.forName(name, false, loader)
                    .getDeclaredConstructor(String.class, RenderType.class, RenderStateShard.class);
            Stannum.LOGGER.debug("Prepared block outline wrapper");
        } catch (ReflectiveOperationException | LinkageError | SecurityException unavailable) {
            Stannum.LOGGER.debug("Skipping optional block outline wrapper", unavailable);
        }
    }

    private static final class DiscardVertices implements VertexConsumer {
        @Override public VertexConsumer m_5483_(double x, double y, double z) { return this; }
        @Override public VertexConsumer m_6122_(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer m_7421_(float u, float v) { return this; }
        @Override public VertexConsumer m_7122_(int u, int v) { return this; }
        @Override public VertexConsumer m_7120_(int u, int v) { return this; }
        @Override public VertexConsumer m_5601_(float x, float y, float z) { return this; }
        @Override public void m_5752_() {}
        @Override public void m_7404_(int r, int g, int b, int a) {}
        @Override public void m_141991_() {}
    }
}
