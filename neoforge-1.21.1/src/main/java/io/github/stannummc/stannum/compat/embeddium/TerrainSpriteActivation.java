package io.github.stannummc.stannum.compat.embeddium;

import org.embeddedt.embeddium.impl.render.texture.SpriteContentsExtended;
import org.embeddedt.embeddium.api.render.texture.SpriteUtil;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;

public final class TerrainSpriteActivation {
    private static long atlasEpoch;

    private TerrainSpriteActivation() {}

    public static long atlasEpoch() {
        return atlasEpoch;
    }

    public static void advanceAtlasEpoch() {
        if (++atlasEpoch <= 0) atlasEpoch = 1;
    }

    public static void mark(TextureAtlasSprite sprite) {
        if (!(sprite.contents() instanceof SpriteContentsExtended contents) || !contents.sodium$isActive()) {
            SpriteUtil.markSpriteActive(sprite);
        }
    }
}
