package io.github.stannummc.stannum.mixin.embeddium;

import me.jellysquid.mods.sodium.client.render.chunk.ChunkUpdateType;
import me.jellysquid.mods.sodium.client.render.chunk.RenderSection;
import me.jellysquid.mods.sodium.client.render.chunk.RenderSectionManager;
import me.jellysquid.mods.sodium.client.render.chunk.compile.ChunkBuildOutput;
import me.jellysquid.mods.sodium.client.render.chunk.compile.executor.ChunkJobCollector;
import me.jellysquid.mods.sodium.client.render.chunk.compile.executor.ChunkJobResult;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedDeque;

@Mixin(value = RenderSectionManager.class, remap = false)
abstract class ChunkRenderSchedulingMixin {
    @Shadow private Map<ChunkUpdateType, ArrayDeque<RenderSection>> rebuildLists;
    @Shadow @Final private ConcurrentLinkedDeque<ChunkJobResult<ChunkBuildOutput>> buildResults;
    @Shadow private boolean needsUpdate;
    @Shadow private ArrayList<ChunkBuildOutput> collectChunkBuildResults() {
        throw new AssertionError();
    }
    @Shadow private static List<ChunkBuildOutput> filterChunkBuildResults(ArrayList<ChunkBuildOutput> results) {
        throw new AssertionError();
    }

    @Unique private static final ChunkUpdateType[] STANNUM_UPDATE_TYPES = ChunkUpdateType.values();
    @Unique private static final boolean STANNUM_SINGLE_MESH_UPLOAD =
            Boolean.parseBoolean(System.getProperty("stannum.singleMeshUpload", "true"));
    @Unique private static final boolean STANNUM_BUDGET_MESH_UPLOAD =
            Boolean.parseBoolean(System.getProperty("stannum.meshUploadBudget", "false"));
    @Unique private static final long STANNUM_UPLOAD_BYTES = 1536L * 1024L;
    @Unique private static final long STANNUM_CATCHUP_UPLOAD_BYTES = 6L * 1024L * 1024L;
    @Unique private static final int STANNUM_UPLOAD_QUEUE_LIMIT = 64;
    @Unique private boolean stannum$immediate;
    @Unique private boolean stannum$geometryChanged;

    @Inject(method = "updateChunks(Z)V", at = @At("HEAD"))
    private void stannum$captureFramePriority(boolean immediate, CallbackInfo callback) {
        stannum$immediate = immediate;
    }

    @Inject(method = "updateChunks(Z)V", at = @At(value = "INVOKE",
            target = "Lme/jellysquid/mods/sodium/client/render/chunk/region/RenderRegionManager;update()V",
            shift = At.Shift.AFTER), cancellable = true)
    private void stannum$skipIdleCollectors(boolean immediate, CallbackInfo callback) {
        // Maintenance runs before this injection. Uploading completed meshes is a separate call.
        for (ChunkUpdateType type : STANNUM_UPDATE_TYPES) {
            var queue = rebuildLists.get(type);
            if (queue == null || !queue.isEmpty()) {
                return;
            }
        }
        callback.cancel();
    }

    @Redirect(method = "submitRebuildTasks(Lme/jellysquid/mods/sodium/client/render/chunk/compile/executor/ChunkJobCollector;"
            + "Lme/jellysquid/mods/sodium/client/render/chunk/ChunkUpdateType;)V", at = @At(value = "INVOKE",
            target = "Lme/jellysquid/mods/sodium/client/render/chunk/compile/executor/ChunkJobCollector;canOffer()Z"))
    private boolean stannum$reserveInitialBuildSlots(ChunkJobCollector collector,
                                                     ChunkJobCollector ignored, ChunkUpdateType type) {
        if (!collector.canOffer()) {
            return false;
        }
        var initialQueue = rebuildLists.get(ChunkUpdateType.INITIAL_BUILD);
        int initialPending = initialQueue == null ? 0 : initialQueue.size();
        if (stannum$immediate || type != ChunkUpdateType.REBUILD || initialPending == 0) {
            return true;
        }
        var rebuildQueue = rebuildLists.get(ChunkUpdateType.REBUILD);
        int rebuildPending = rebuildQueue == null ? 0 : rebuildQueue.size();
        var access = (ChunkJobCollectorAccess) collector;
        int budget = access.stannum$getBudget();
        int reserve = (initialPending >= 32 || initialPending > (long) rebuildPending * 2L)
                ? Math.min(initialPending, Math.max(2, (budget * 3) / 4))
                : Math.min(initialPending, Math.max(1, budget / 4));
        // Embeddium submits REBUILD before INITIAL_BUILD using the same collector.
        return budget <= 1 || access.stannum$getSubmitted().size() < budget - reserve;
    }

    @Inject(method = "uploadChunks()V", at = @At("HEAD"), cancellable = true)
    private void stannum$skipEmptyUpload(CallbackInfo callback) {
        if (buildResults.isEmpty()) {
            callback.cancel();
        }
        // Keep the native visibility update if another Mixin owns the filter redirect.
        stannum$geometryChanged = true;
    }

    @Redirect(method = "uploadChunks()V", at = @At(value = "INVOKE",
            target = "Lme/jellysquid/mods/sodium/client/render/chunk/RenderSectionManager;collectChunkBuildResults()Ljava/util/ArrayList;"))
    private ArrayList<ChunkBuildOutput> stannum$collectUploadBatch(RenderSectionManager manager) {
        if (!STANNUM_BUDGET_MESH_UPLOAD || stannum$immediate) {
            return collectChunkBuildResults();
        }
        int pending = buildResults.size();
        if (pending <= 2) {
            return collectChunkBuildResults();
        }
        boolean catchUp = pending > STANNUM_UPLOAD_QUEUE_LIMIT;
        long byteBudget = catchUp ? STANNUM_CATCHUP_UPLOAD_BYTES : STANNUM_UPLOAD_BYTES;
        int minItems = catchUp ? Math.max(8, pending / 4) : 2;
        var submitted = new ArrayList<ChunkBuildOutput>(Math.min(pending, Math.max(minItems, 16)));
        long bytes = 0;
        ChunkJobResult<ChunkBuildOutput> job;
        while ((job = buildResults.peek()) != null) {
            var output = job.unwrap();
            long nextBytes = 0;
            for (var mesh : output.meshes.values()) {
                var vertices = mesh.getVertexData();
                var indices = mesh.getIndexData();
                nextBytes += vertices == null ? 0 : vertices.getLength();
                nextBytes += indices == null ? 0 : indices.getLength();
            }
            if (submitted.size() >= minItems && bytes + nextBytes > byteBudget) {
                break;
            }
            // The render thread owns collection. Workers only append completed jobs.
            buildResults.poll();
            submitted.add(output);
            bytes += nextBytes;
        }
        return submitted;
    }

    @Inject(method = "filterChunkBuildResults(Ljava/util/ArrayList;)Ljava/util/List;", at = @At("HEAD"), cancellable = true)
    private static void stannum$filterSmallBuildBatch(ArrayList<ChunkBuildOutput> results,
                                                      CallbackInfoReturnable<List<ChunkBuildOutput>> callback) {
        int count = results.size();
        if (!STANNUM_SINGLE_MESH_UPLOAD || count == 0 || count > 4) {
            return;
        }
        for (int i = 0; i < count; i++) {
            ChunkBuildOutput output = results.get(i);
            if (output.render.isDisposed() || output.render.getLastBuiltFrame() > output.buildTime) {
                if (count == 1) {
                    callback.setReturnValue(List.of());
                }
                return;
            }
            for (int previous = 0; previous < i; previous++) {
                if (results.get(previous).render == output.render) {
                    return;
                }
            }
        }
        callback.setReturnValue(results);
    }

    @Redirect(method = "processChunkBuildResults(Ljava/util/ArrayList;)V", at = @At(value = "INVOKE",
            target = "Lme/jellysquid/mods/sodium/client/render/chunk/RenderSectionManager;filterChunkBuildResults(Ljava/util/ArrayList;)Ljava/util/List;"))
    private List<ChunkBuildOutput> stannum$inspectAcceptedUploads(ArrayList<ChunkBuildOutput> submitted) {
        var results = filterChunkBuildResults(submitted);
        stannum$geometryChanged = stannum$immediate;
        for (int i = 0; !stannum$geometryChanged && i < results.size(); i++) {
            var output = results.get(i);
            stannum$geometryChanged = output.info != null || !output.isIndexOnlyUpload();
        }
        return results;
    }

    @Redirect(method = "uploadChunks()V", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD,
            target = "Lme/jellysquid/mods/sodium/client/render/chunk/RenderSectionManager;needsUpdate:Z"))
    private void stannum$keepRenderListForIndexOnlyUpload(RenderSectionManager manager, boolean update) {
        // Discarded meshes and index-only uploads leave the visibility graph intact.
        needsUpdate |= update && stannum$geometryChanged;
    }
}
