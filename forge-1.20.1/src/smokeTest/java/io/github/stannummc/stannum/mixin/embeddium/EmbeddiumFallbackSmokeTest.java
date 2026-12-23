package io.github.stannummc.stannum.mixin.embeddium;

import com.mojang.blaze3d.platform.NativeImage;
import me.jellysquid.mods.sodium.client.render.chunk.RenderSectionManager;
import me.jellysquid.mods.sodium.client.render.chunk.compile.ChunkBuildOutput;
import me.jellysquid.mods.sodium.client.render.chunk.compile.executor.ChunkJobResult;
import me.jellysquid.mods.sodium.client.render.chunk.lists.SortedRenderLists;
import me.jellysquid.mods.sodium.client.render.texture.SpriteContentsExtended;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.concurrent.ConcurrentLinkedDeque;

public final class EmbeddiumFallbackSmokeTest {
    private static final ResourceLocation TEXTURE = new ResourceLocation("stannum_test", "sprite");

    public static void main(String[] args) throws Exception {
        testSpriteScanFallback();
        testMeshVisibilityFallback();
        System.out.println("PASS: Embeddium retains native sprite scan and mesh visibility updates when redirects are bypassed.");
    }

    private static void testSpriteScanFallback() throws Exception {
        var mixin = new TerrainSpriteSchedulingMixin() {};
        Class<?> type = TerrainSpriteSchedulingMixin.class;
        var lists = SortedRenderLists.empty();
        field(type, "renderLists").set(mixin, lists);
        field(type, "stannum$visibleSprites").set(mixin, new ArrayList<TextureAtlasSprite>());

        var terrainPass = field(type, "stannum$terrainPass");
        var scanEpoch = field(type, "stannum$scanEpoch");
        var cachedLists = field(type, "stannum$spriteLists");
        var fullScanEpoch = field(type, "stannum$fullScanEpoch");

        var finish = type.getDeclaredMethod("stannum$finishTerrainSpritePass", CallbackInfo.class);
        var mark = type.getDeclaredMethod("stannum$markTerrainSpriteOnce", TextureAtlasSprite.class);
        finish.setAccessible(true);
        mark.setAccessible(true);

        var callback = new CallbackInfo("tickVisibleRenders", true);
        terrainPass.setLong(mixin, 1);
        scanEpoch.setLong(mixin, 7);
        finish.invoke(mixin, callback); // A competing redirect handled marking.
        check(cachedLists.get(mixin) == null, "A scan without our marker must retain the native loop");
        check(fullScanEpoch.getLong(mixin) == 0, "A scan without our marker must not publish an incremental epoch");

        try (var contents = new TrackingContents()) {
            terrainPass.setLong(mixin, 2);
            scanEpoch.setLong(mixin, 7);
            mark.invoke(mixin, new TestSprite(contents));
            finish.invoke(mixin, callback);
            check(contents.sodium$isActive(), "Captured sprite should be marked");
            check(cachedLists.get(mixin) == lists && fullScanEpoch.getLong(mixin) == 7,
                    "A captured list should be reusable");
        }
    }

    private static java.lang.reflect.Field field(Class<?> type, String name) throws ReflectiveOperationException {
        var field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void testMeshVisibilityFallback() throws Exception {
        var mixin = new ChunkRenderSchedulingMixin() {};
        Class<?> type = ChunkRenderSchedulingMixin.class;
        var queue = new ConcurrentLinkedDeque<ChunkJobResult<ChunkBuildOutput>>();
        queue.add(ChunkJobResult.successfully(null));
        field(type, "buildResults").set(mixin, queue);

        var begin = type.getDeclaredMethod("stannum$skipEmptyUpload", CallbackInfo.class);
        var write = type.getDeclaredMethod("stannum$keepRenderListForIndexOnlyUpload",
                RenderSectionManager.class, boolean.class);
        begin.setAccessible(true);
        write.setAccessible(true);
        begin.invoke(mixin, new CallbackInfo("uploadChunks", true));
        write.invoke(mixin, null, true); // The filter redirect did not classify the upload.
        check(field(type, "needsUpdate").getBoolean(mixin), "An unclassified upload must preserve the native visibility update");
    }

    private static final class TrackingContents extends SpriteContents implements SpriteContentsExtended {
        private boolean active;

        TrackingContents() {
            super(TEXTURE, new FrameSize(1, 1), new NativeImage(1, 1, true), AnimationMetadataSection.f_119012_);
        }

        @Override public void sodium$setActive(boolean active) { this.active = active; }
        @Override public boolean sodium$isActive() { return active; }
        @Override public boolean sodium$hasAnimation() { return false; }
    }

    private static final class TestSprite extends TextureAtlasSprite {
        TestSprite(SpriteContents contents) {
            super(TEXTURE, contents, 1, 1, 0, 0);
        }
    }

    private static void check(boolean condition, String failure) {
        if (!condition) {
            throw new AssertionError(failure);
        }
    }
}
