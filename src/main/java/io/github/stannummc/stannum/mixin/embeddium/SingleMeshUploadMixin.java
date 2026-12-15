package io.github.stannummc.stannum.mixin.embeddium;

import me.jellysquid.mods.sodium.client.gl.device.CommandList;
import me.jellysquid.mods.sodium.client.render.chunk.compile.ChunkBuildOutput;
import me.jellysquid.mods.sodium.client.render.chunk.region.RenderRegion;
import me.jellysquid.mods.sodium.client.render.chunk.region.RenderRegionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Collection;
import java.util.List;

@Mixin(value = RenderRegionManager.class, remap = false)
abstract class SingleMeshUploadMixin {
    @Shadow private void uploadMeshes(CommandList commands, RenderRegion region, Collection<ChunkBuildOutput> results) {
        throw new AssertionError();
    }

    @Shadow private void uploadResorts(CommandList commands, RenderRegion region, Collection<ChunkBuildOutput> results) {
        throw new AssertionError();
    }

    @Unique private static final boolean STANNUM_SINGLE_MESH_UPLOAD =
            Boolean.parseBoolean(System.getProperty("stannum.singleMeshUpload", "true"));

    @Inject(method = "uploadMeshes(Lme/jellysquid/mods/sodium/client/gl/device/CommandList;Ljava/util/Collection;)V",
            at = @At("HEAD"), cancellable = true)
    private void stannum$uploadHomogeneousBatch(CommandList commands, Collection<ChunkBuildOutput> results, CallbackInfo callback) {
        if (!STANNUM_SINGLE_MESH_UPLOAD) {
            return;
        }
        var entries = results.iterator();
        if (!entries.hasNext()) {
            callback.cancel();
            return;
        }
        ChunkBuildOutput output = entries.next();
        RenderRegion region = output.render.getRegion();
        boolean indexOnly = output.isIndexOnlyUpload();
        while (entries.hasNext()) {
            ChunkBuildOutput next = entries.next();
            if (next.render.getRegion() != region || next.isIndexOnlyUpload() != indexOnly) {
                return;
            }
        }
        uploadMeshes(commands, region, indexOnly ? List.of() : results);
        uploadResorts(commands, region, indexOnly ? results : List.of());
        callback.cancel();
    }
}
