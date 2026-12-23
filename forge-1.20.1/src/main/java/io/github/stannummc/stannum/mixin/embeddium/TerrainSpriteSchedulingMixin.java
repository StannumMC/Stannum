package io.github.stannummc.stannum.mixin.embeddium;

import com.mojang.blaze3d.systems.RenderSystem;
import io.github.stannummc.stannum.compat.embeddium.RenderSectionSpriteMark;
import io.github.stannummc.stannum.compat.embeddium.TerrainSpriteActivation;
import io.github.stannummc.stannum.compat.embeddium.TerrainSpriteMark;
import io.github.stannummc.stannum.compat.oculus.OculusShadowState;
import me.jellysquid.mods.sodium.client.render.chunk.RenderSection;
import me.jellysquid.mods.sodium.client.render.chunk.RenderSectionManager;
import me.jellysquid.mods.sodium.client.render.chunk.lists.ChunkRenderList;
import me.jellysquid.mods.sodium.client.render.chunk.lists.SortedRenderLists;
import me.jellysquid.mods.sodium.client.render.texture.SpriteUtil;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.embeddedt.embeddium.impl.render.chunk.compile.GlobalChunkBuildContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.Iterator;

@Mixin(value = RenderSectionManager.class, remap = false)
abstract class TerrainSpriteSchedulingMixin {
    @Shadow private SortedRenderLists renderLists;

    @Unique private static long stannum$nextTerrainPass;
    @Unique private long stannum$terrainPass;
    @Unique private long stannum$incrementalEpoch;
    @Unique private long stannum$scanEpoch;
    @Unique private long stannum$fullScanEpoch;
    @Unique private long stannum$lastMarkedEpoch;
    @Unique private SortedRenderLists stannum$spriteLists;
    @Unique private ArrayList<TextureAtlasSprite> stannum$visibleSprites;
    @Unique private boolean stannum$passStarted;
    @Unique private boolean stannum$redirectObserved;
    @Unique private boolean stannum$expectedSpriteMark;
    @Unique private boolean stannum$markObserved;

    @Unique
    private static boolean stannum$hasAnySpriteSections(SortedRenderLists lists) {
        if (lists == null) {
            return false;
        }
        for (Iterator<ChunkRenderList> it = lists.iterator(); it.hasNext(); ) {
            ChunkRenderList list = it.next();
            if (list != null && list.getSectionsWithSpritesCount() > 0) {
                return true;
            }
        }
        return false;
    }

    @Inject(method = "tickVisibleRenders()V", at = @At("HEAD"), cancellable = true)
    private void stannum$beginTerrainSpritePass(CallbackInfo callback) {
        boolean track = RenderSystem.isOnRenderThread() && GlobalChunkBuildContext.get() == null;
        stannum$terrainPass = 0;
        stannum$scanEpoch = 0;
        stannum$incrementalEpoch = 0;
        stannum$passStarted = false;
        stannum$redirectObserved = false;
        stannum$expectedSpriteMark = false;
        stannum$markObserved = false;
        if (!track) {
            stannum$spriteLists = null;
            stannum$visibleSprites = null;
            stannum$fullScanEpoch = 0;
            stannum$lastMarkedEpoch = 0;
            return;
        }
        long epoch = TerrainSpriteActivation.atlasEpoch();
        if (stannum$spriteLists == renderLists && stannum$visibleSprites != null) {
            if (epoch == 0 || stannum$lastMarkedEpoch != epoch) {
                for (int i = 0, n = stannum$visibleSprites.size(); i < n; i++) {
                    TerrainSpriteActivation.mark(stannum$visibleSprites.get(i));
                }
                stannum$lastMarkedEpoch = epoch;
            }
            callback.cancel();
            return;
        }
        if (epoch != 0 && stannum$fullScanEpoch == epoch) {
            // Re-scanning within the same 20 Hz atlas tick (e.g. camera pitch/yaw movement):
            // skip sections already marked in this atlas epoch and only activate newly revealed sections.
            stannum$incrementalEpoch = epoch;
            return;
        }
        if (stannum$visibleSprites == null) {
            stannum$visibleSprites = new ArrayList<>();
        } else {
            stannum$visibleSprites.clear();
        }
        stannum$spriteLists = null;
        stannum$terrainPass = ++stannum$nextTerrainPass;
        stannum$scanEpoch = epoch;
        stannum$passStarted = true;
    }

    @Redirect(method = "tickVisibleRenders()V", at = @At(value = "INVOKE",
            target = "Lme/jellysquid/mods/sodium/client/render/chunk/RenderSection;getAnimatedSprites()[Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;"))
    private TextureAtlasSprite[] stannum$filterVisitedSectionSprites(RenderSection section) {
        stannum$redirectObserved = true;
        TextureAtlasSprite[] sprites = section.getAnimatedSprites();
        if (sprites == null || sprites.length == 0) {
            return null;
        }
        if (stannum$incrementalEpoch != 0 && section instanceof RenderSectionSpriteMark mark) {
            return mark.stannum$claimAtlasEpoch(stannum$incrementalEpoch) ? sprites : null;
        }
        if (stannum$terrainPass != 0 && stannum$scanEpoch != 0
                && section instanceof RenderSectionSpriteMark mark) {
            mark.stannum$claimAtlasEpoch(stannum$scanEpoch);
        }
        if (stannum$terrainPass != 0) {
            stannum$expectedSpriteMark = true;
        }
        return sprites;
    }

    @Redirect(method = "tickVisibleRenders()V", at = @At(value = "INVOKE",
            target = "Lme/jellysquid/mods/sodium/client/render/texture/SpriteUtil;markSpriteActive(Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;)V"))
    private void stannum$markTerrainSpriteOnce(TextureAtlasSprite sprite) {
        if (sprite == null) {
            SpriteUtil.markSpriteActive(null);
        } else if (stannum$incrementalEpoch != 0) {
            TerrainSpriteActivation.mark(sprite);
        } else if (stannum$terrainPass == 0) {
            SpriteUtil.markSpriteActive(sprite);
        } else {
            stannum$markObserved = true;
            if (!((Object) sprite instanceof TerrainSpriteMark mark)
                    || mark.stannum$claimTerrainPass(stannum$terrainPass)) {
                stannum$visibleSprites.add(sprite);
                TerrainSpriteActivation.mark(sprite);
            }
        }
    }

    @Inject(method = "tickVisibleRenders()V", at = @At("RETURN"))
    private void stannum$finishTerrainSpritePass(CallbackInfo callback) {
        // Another Mixin can win the markSpriteActive redirect on non-empty sprite sections.
        // Publish the cached list when our marker ran OR when a started scan genuinely had 0 sprites.
        boolean safeZeroSpritePass = stannum$passStarted
                && !stannum$expectedSpriteMark
                && (stannum$redirectObserved || !stannum$hasAnySpriteSections(renderLists));
        if (stannum$terrainPass != 0 && (stannum$markObserved || safeZeroSpritePass)) {
            stannum$spriteLists = renderLists;
            stannum$fullScanEpoch = stannum$scanEpoch;
            stannum$lastMarkedEpoch = stannum$scanEpoch;
        }
        stannum$terrainPass = 0;
        stannum$scanEpoch = 0;
        stannum$incrementalEpoch = 0;
        stannum$passStarted = false;
        stannum$redirectObserved = false;
        stannum$expectedSpriteMark = false;
        stannum$markObserved = false;
    }

    @Unique private static final boolean STANNUM_SHADOW_SPRITE_GUARD =
            Boolean.parseBoolean(System.getProperty("stannum.preserveSpritesDuringShadow", "true"));

    @Inject(method = "resetRenderLists()V", at = @At("HEAD"))
    private void stannum$invalidateTerrainSprites(CallbackInfo callback) {
        if (STANNUM_SHADOW_SPRITE_GUARD && OculusShadowState.isShadowPass()) {
            return;
        }
        stannum$spriteLists = null;
    }

    @Inject(method = "updateSectionInfo(Lme/jellysquid/mods/sodium/client/render/chunk/RenderSection;"
            + "Lme/jellysquid/mods/sodium/client/render/chunk/data/BuiltSectionInfo;)V", at = @At("HEAD"))
    private void stannum$invalidateTerrainSpritesOnSectionUpdate(CallbackInfo callback) {
        stannum$spriteLists = null;
    }
}
