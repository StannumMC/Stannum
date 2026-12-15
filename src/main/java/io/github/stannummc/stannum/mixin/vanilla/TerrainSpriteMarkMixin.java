package io.github.stannummc.stannum.mixin.vanilla;

import io.github.stannummc.stannum.compat.embeddium.TerrainSpriteMark;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(TextureAtlasSprite.class)
abstract class TerrainSpriteMarkMixin implements TerrainSpriteMark {
    @Unique private long stannum$lastTerrainPass;

    @Override
    public boolean stannum$claimTerrainPass(long pass) {
        if (stannum$lastTerrainPass == pass) {
            return false;
        }
        stannum$lastTerrainPass = pass;
        return true;
    }
}
