package io.github.stannummc.stannum.compat.embeddium;

import me.jellysquid.mods.sodium.client.render.texture.SpriteContentsExtended;
import me.jellysquid.mods.sodium.client.render.texture.SpriteUtil;
import net.irisshaders.iris.texture.pbr.SpriteContentsExtension;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;

/**
 * Deduplicated sprite activation compatible with Embeddium alone as well as any 1.20.1 version of
 * Oculus or Mekalus that attaches PBR sprite holders.
 */
public final class TerrainSpriteActivation {
    private static final boolean PBR_EXTENSION_PRESENT = hasPbrExtension();
    private static long atlasEpoch = 1L;
    private static boolean atlasHookActive;

    private TerrainSpriteActivation() {}

    public static long atlasEpoch() {
        return atlasHookActive ? atlasEpoch : 0L;
    }

    public static void advanceAtlasEpoch() {
        atlasHookActive = true;
        if (++atlasEpoch <= 0L) {
            atlasEpoch = 1L;
        }
    }

    private static boolean hasPbrExtension() {
        try {
            Class<?> cls = Class.forName("net.irisshaders.iris.texture.pbr.SpriteContentsExtension",
                    false, TerrainSpriteActivation.class.getClassLoader());
            cls.getMethod("getPBRHolder");
            return true;
        } catch (Throwable absent) {
            return false;
        }
    }

    public static void mark(TextureAtlasSprite sprite) {
        var contents = sprite.m_245424_();
        // The atlas tick resets sodium$isActive; Oculus/Mekalus also marks attached PBR sprites when present.
        if (!(contents instanceof SpriteContentsExtended extended)
                || !extended.sodium$isActive()
                || (PBR_EXTENSION_PRESENT && PbrCheck.hasAttachedPbr(contents))) {
            SpriteUtil.markSpriteActive(sprite);
        }
    }

    private static final class PbrCheck {
        static boolean hasAttachedPbr(Object contents) {
            return contents instanceof SpriteContentsExtension pbr && pbr.getPBRHolder() != null;
        }
    }
}
