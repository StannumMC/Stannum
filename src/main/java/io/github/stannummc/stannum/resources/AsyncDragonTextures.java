package io.github.stannummc.stannum.resources;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.Util;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class AsyncDragonTextures {
    public interface GenerationTracker {
        boolean stannum$isGenerationActive(int expected);
    }

    public static final boolean ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.asyncDragonTextures", "true"));
    private static final Logger LOGGER = LogManager.getLogger("Stannum/DragonTextures");
    private static NativeImage placeholder;

    private AsyncDragonTextures() {}

    public static void load(AbstractTexture texture, ResourceManager manager, List<String> layeredNames,
                            int generation, GenerationTracker tracker) {
        if (layeredNames == null || layeredNames.isEmpty() || layeredNames.get(0) == null) {
            LOGGER.error("Couldn't load layered image");
            return;
        }
        List<String> layers = new ArrayList<>(layeredNames);
        if (RenderSystem.isOnRenderThread()) {
            preparePlaceholder(texture);
            Util.m_183991_().execute(() -> composeAndScheduleUpload(texture, manager, layers, generation, tracker));
        } else {
            composeAndScheduleUpload(texture, manager, layers, generation, tracker);
        }
    }

    private static void preparePlaceholder(AbstractTexture texture) {
        int glId = texture.m_117963_();
        TextureUtil.prepareImage(glId, 1, 1);
        if (placeholder == null) {
            placeholder = new NativeImage(1, 1, true);
        }
        placeholder.m_85040_(0, 0, 0, false);
    }

    private static void composeAndScheduleUpload(AbstractTexture texture, ResourceManager manager,
                                                 List<String> layers, int generation, GenerationTracker tracker) {
        if (!tracker.stannum$isGenerationActive(generation)) {
            return;
        }
        NativeImage composed = composeLayers(manager, layers, generation, tracker);
        if (composed == null) {
            return;
        }
        if (!tracker.stannum$isGenerationActive(generation)) {
            composed.close();
            return;
        }
        if (!RenderSystem.isOnRenderThreadOrInit()) {
            RenderSystem.recordRenderCall(() -> uploadOrClose(texture, composed, generation, tracker));
        } else {
            uploadOrClose(texture, composed, generation, tracker);
        }
    }

    private static void uploadOrClose(AbstractTexture texture, NativeImage composed,
                                      int generation, GenerationTracker tracker) {
        try {
            if (tracker.stannum$isGenerationActive(generation)) {
                TextureUtil.prepareImage(texture.m_117963_(), composed.m_84982_(), composed.m_85084_());
                composed.m_85040_(0, 0, 0, true);
            } else {
                composed.close();
            }
        } catch (Throwable t) {
            composed.close();
            LOGGER.error("Couldn't upload layered image", t);
        }
    }

    private static NativeImage composeLayers(ResourceManager manager, List<String> layers,
                                             int generation, GenerationTracker tracker) {
        NativeImage base = null;
        try {
            Optional<Resource> baseResource = manager.m_213713_(new ResourceLocation(layers.get(0)));
            if (baseResource.isEmpty()) {
                LOGGER.error("Couldn't load layered image");
                return null;
            }
            try (InputStream baseStream = baseResource.get().m_215507_()) {
                base = NativeImage.m_85058_(baseStream);
            }
            for (int idx = 1, count = layers.size(); idx < count; idx++) {
                if (!tracker.stannum$isGenerationActive(generation)) {
                    base.close();
                    return null;
                }
                String layerName = layers.get(idx);
                if (layerName == null) {
                    continue;
                }
                Optional<Resource> overlayResource = manager.m_213713_(new ResourceLocation(layerName));
                if (overlayResource.isEmpty()) {
                    LOGGER.warn("Missing dragon overlay layer: {}", layerName);
                    continue;
                }
                try (InputStream overlayStream = overlayResource.get().m_215507_();
                     NativeImage overlay = NativeImage.m_85058_(overlayStream)) {
                    int height = Math.min(overlay.m_85084_(), base.m_85084_());
                    int width = Math.min(overlay.m_84982_(), base.m_84982_());
                    for (int y = 0; y < height; y++) {
                        for (int x = 0; x < width; x++) {
                            base.m_166411_(x, y, overlay.m_84985_(x, y));
                        }
                    }
                }
            }
            return base;
        } catch (Throwable t) {
            if (base != null) {
                base.close();
            }
            LOGGER.error("Couldn't load layered image", t);
            return null;
        }
    }
}
