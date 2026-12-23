package io.github.stannummc.stannum.engine;

import io.github.stannummc.stannum.engine.render.FinalPassBarrierPatcher;
import io.github.stannummc.stannum.engine.terrain.ChunkMeshingCirPatcher;
import io.github.stannummc.stannum.engine.terrain.DirectQuadSortPatcher;
import io.github.stannummc.stannum.engine.terrain.EmbeddiumQuadSortPatcher;
import io.github.stannummc.stannum.engine.terrain.TerrainDrawCommandsPatcher;
import io.github.stannummc.stannum.engine.terrain.TerrainQueuePatcher;
import io.github.stannummc.stannum.natives.NativeKernels;

import io.github.stannummc.stannum.compat.oculus.OculusShaderDeoptPatcher;
import java.util.List;
import static io.github.stannummc.stannum.engine.MixinModules.matchesBody;

final class RenderMixinModules {
    private RenderMixinModules() {}

    static MixinModule geckolib() {
        String renderer = "software.bernie.geckolib.renderer.GeoRenderer";
        String signature = "(Lcom/mojang/blaze3d/vertex/PoseStack;Lsoftware/bernie/geckolib/cache/object/";
        String args = ";Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V";
        return MixinModule.forMod("geckolib", "geckolib", "GeckoLib", "geckolib")
                .group(List.of("GeoBoneBatchMixin", "GeoRendererArenaMixin"),
                        List.of("stannum.geckolibNativeArena", "stannum.nativeEntityArena", "stannum.native"), p ->
                        matchesBody(p, renderer, "renderCubesOfBone,renderCube,createVerticesOfQuad",
                                "210e6f1bcd95f6fb2445f33416fdaebca15bb491b120cc3fc52b1252a5c866c3")
                                && p.methodCallsOnce(renderer, "renderCubesOfBone", signature + "GeoBone" + args,
                                renderer, "renderCube", signature + "GeoCube" + args)
                                && p.hasMethod("software.bernie.geckolib.cache.object.GeoBone", "getCubes", "()Ljava/util/List;")
                                && p.hasMethod("software.bernie.geckolib.util.RenderUtil", "isFlatQuad",
                                "(Lsoftware/bernie/geckolib/cache/object/GeoCube;Lsoftware/bernie/geckolib/cache/object/GeoQuad;)Z"))
                .build();
    }

    static MixinModule embeddium() {
        String section = "org.embeddedt.embeddium.impl.render.chunk.RenderSection";
        String sectionInfo = "Lorg/embeddedt/embeddium/impl/render/chunk/data/BuiltSectionInfo;";
        String sprite = "Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;";
        String chunkRenderList = "org.embeddedt.embeddium.impl.render.chunk.lists.ChunkRenderList";
        String builder = "org.embeddedt.embeddium.impl.render.chunk.compile.executor.ChunkBuilder";
        String collector = "org.embeddedt.embeddium.impl.render.chunk.compile.executor.ChunkJobCollector";
        String submit = "(Lorg/embeddedt/embeddium/impl/render/chunk/compile/executor/ChunkJobCollector;"
                + "Lorg/embeddedt/embeddium/impl/render/chunk/ChunkUpdateType;)V";
        String sectionMgr = "org.embeddedt.embeddium.impl.render.chunk.RenderSectionManager";
        String clonedCache = "org.embeddedt.embeddium.impl.world.cloned.ClonedChunkSectionCache";
        String clonedSection = "org.embeddedt.embeddium.impl.world.cloned.ClonedChunkSection";
        String biomeSlice = "org.embeddedt.embeddium.impl.world.biome.BiomeSlice";
        String biomeColorCache = "org.embeddedt.embeddium.impl.world.biome.BiomeColorCache";
        String regionMgr = "org.embeddedt.embeddium.impl.render.chunk.region.RenderRegionManager";
        String deviceRes = "org.embeddedt.embeddium.impl.render.chunk.region.RenderRegion$DeviceResources";
        String meshingTask = "org.embeddedt.embeddium.impl.render.chunk.compile.tasks.ChunkBuilderMeshingTask";
        String worldSlice = "org.embeddedt.embeddium.impl.world.WorldSlice";

        return MixinModule.forMod("embeddium", "embeddium", "Embeddium", "embeddium")
                .anchors(sectionMgr, builder)
                .mixin("TerrainDrawCommandsMixin", "stannum.sparseTerrainCommands", TerrainDrawCommandsPatcher::matches)
                .mixin("EmbeddiumQuadSortScratchMixin", EmbeddiumQuadSortPatcher.PROPERTY,
                        EmbeddiumQuadSortPatcher::matchesImmediate)
                .mixin("EmbeddiumChunkQuadSortScratchMixin", EmbeddiumQuadSortPatcher.PROPERTY,
                        EmbeddiumQuadSortPatcher::matchesChunks)
                .mixin("ChunkBufferSorterDirectMixin", DirectQuadSortPatcher.PROPERTY,
                        p -> NativeKernels.hasBundledNativeLibrary() && DirectQuadSortPatcher.matches(p))
                .mixin("NativeMeshUnpackMixin", List.of("stannum.native", "stannum.nativeMeshUnpack"),
                        p -> NativeKernels.hasBundledNativeLibrary() && NativeKernelPatcher.matchesMesh(p))
                .group(List.of("TerrainOcclusionQueueMixin", "TerrainWriteQueueMixin"), TerrainQueuePatcher.PROPERTY,
                        TerrainQueuePatcher::matches)
                .group(List.of("ChunkJobCollectorAccess", "ChunkRenderSchedulingMixin"), p ->
                        p.hasField(collector, "budget", "I")
                                && p.hasField(collector, "submitted", "Ljava/util/List;")
                                && p.hasField(sectionMgr, "rebuildLists", "Ljava/util/Map;")
                                && p.hasField(sectionMgr, "buildResults", "Ljava/util/concurrent/ConcurrentLinkedDeque;")
                                && p.hasField(sectionMgr, "needsUpdate", "Z")
                                && p.methodCallsOnce(sectionMgr, "updateChunks", "(Z)V", regionMgr, "update", "()V")
                                && p.methodCallsOnce(sectionMgr, "submitRebuildTasks", submit, collector, "canOffer", "()Z")
                                && p.methodCallsOnce(sectionMgr, "uploadChunks", "()V", sectionMgr,
                                "collectChunkBuildResults", "()Ljava/util/ArrayList;")
                                && p.methodCallsOnce(sectionMgr, "processChunkBuildResults", "(Ljava/util/ArrayList;)V",
                                sectionMgr, "filterChunkBuildResults", "(Ljava/util/ArrayList;)Ljava/util/List;")
                                && p.methodWritesFieldOnce(sectionMgr, "uploadChunks", "()V", sectionMgr, "needsUpdate", "Z"))
                .group(List.of("TerrainSpriteSchedulingMixin", "RenderSectionSpriteMixin",
                                "vanilla.TerrainSpriteMarkMixin", "vanilla.TextureAtlasEpochMixin"),
                        List.of("stannum.module.vanilla_client_core", "stannum.mod.minecraft"), p ->
                        p.findMod("iris") == null
                                && p.hasMethod(section, "setInfo", "(" + sectionInfo + ")V")
                                && p.hasField("net.minecraft.client.renderer.texture.TextureAtlas", "LOCATION_BLOCKS",
                                "Lnet/minecraft/resources/ResourceLocation;")
                                && p.hasField("net.minecraft.client.renderer.texture.TextureAtlas", "location",
                                "Lnet/minecraft/resources/ResourceLocation;")
                                && p.hasMethod("net.minecraft.client.renderer.texture.TextureAtlas", "cycleAnimationFrames", "()V")
                                && p.hasMethod("org.embeddedt.embeddium.impl.render.chunk.compile.GlobalChunkBuildContext",
                                "get", "()Lorg/embeddedt/embeddium/impl/render/chunk/compile/ChunkBuildContext;")
                                && p.hasMethod("org.embeddedt.embeddium.impl.render.texture.SpriteContentsExtended",
                                "sodium$isActive", "()Z")
                                && p.hasField(sectionMgr, "renderLists",
                                "Lorg/embeddedt/embeddium/impl/render/chunk/lists/SortedRenderLists;")
                                && p.hasMethod(chunkRenderList, "getSectionsWithSpritesCount", "()I")
                                && p.hasMethod(sectionMgr, "resetRenderLists", "()V")
                                && p.hasMethod(sectionMgr, "updateSectionInfo",
                                "(Lorg/embeddedt/embeddium/impl/render/chunk/RenderSection;" + sectionInfo + ")V")
                                && p.methodCallsOnce(sectionMgr, "tickVisibleRenders", "()V", section,
                                "getAnimatedSprites", "()[" + sprite)
                                && p.methodCallsOnce(sectionMgr, "tickVisibleRenders", "()V",
                                "org.embeddedt.embeddium.api.render.texture.SpriteUtil",
                                "markSpriteActive", "(" + sprite + ")V"))
                .mixin("ClonedSectionExpiryMixin", p ->
                        p.hasField(clonedCache, "MAX_CACHE_DURATION", "J")
                                && p.hasField(clonedCache, "positionToEntry",
                                "Lit/unimi/dsi/fastutil/longs/Long2ReferenceLinkedOpenHashMap;")
                                && p.hasField(clonedCache, "time", "J")
                                && p.methodHasIntConstant(clonedCache, "acquire", null, 512)
                                && p.hasMethod(clonedCache, "cleanup", "()V"))
                .mixin("SingleMeshUploadMixin", "stannum.singleMeshUpload", p ->
                        p.hasMethod(regionMgr, "uploadMeshes",
                                "(Lorg/embeddedt/embeddium/impl/gl/device/CommandList;Ljava/util/Collection;)V")
                                && p.hasMethod(regionMgr, "uploadMeshes",
                                "(Lorg/embeddedt/embeddium/impl/gl/device/CommandList;"
                                        + "Lorg/embeddedt/embeddium/impl/render/chunk/region/RenderRegion;"
                                        + "Ljava/util/Collection;)V")
                                && p.hasMethod(regionMgr, "uploadResorts",
                                "(Lorg/embeddedt/embeddium/impl/gl/device/CommandList;"
                                        + "Lorg/embeddedt/embeddium/impl/render/chunk/region/RenderRegion;"
                                        + "Ljava/util/Collection;)V"))
                .mixin("RenderRegionCapacityMixin", p ->
                        p.methodHasIntConstant(deviceRes, "<init>", null, 193536)
                                && p.methodHasIntConstant(deviceRes, "<init>", null, 145152))
                .mixin("ChunkMeshingRenderTypesMixin", "stannum.fastMeshingRenderTypes", p ->
                        p.methodCalls(meshingTask, "execute",
                                "(Lorg/embeddedt/embeddium/impl/render/chunk/compile/ChunkBuildContext;"
                                        + "Lorg/embeddedt/embeddium/impl/util/task/CancellationToken;)"
                                        + "Lorg/embeddedt/embeddium/impl/render/chunk/compile/ChunkBuildOutput;",
                                "net/neoforged/neoforge/client/ChunkRenderTypeSet",
                                "iterator", "()Ljava/util/Iterator;"))
                .mixin("ClonedSectionBlockEntitiesMixin", p ->
                        p.hasMethod(clonedSection, "copyBlockEntities",
                                "(Lnet/minecraft/world/level/chunk/LevelChunk;Lnet/minecraft/core/SectionPos;)"
                                        + "Lit/unimi/dsi/fastutil/ints/Int2ReferenceMap;")
                                && p.hasMethod(worldSlice, "getLocalBlockIndex", "(III)I"))
                .group(List.of("BiomeSliceUniformMixin", "BiomeColorCacheUniformMixin"), p ->
                        p.hasField(biomeSlice, "biomes", "[Lnet/minecraft/core/Holder;")
                                && p.methodCallsOnce(biomeSlice, "update",
                                "(Lnet/minecraft/client/multiplayer/ClientLevel;"
                                        + "Lorg/embeddedt/embeddium/impl/world/cloned/ChunkRenderContext;)V",
                                biomeSlice, "copyBiomeData",
                                "(Lnet/minecraft/world/level/Level;"
                                        + "Lorg/embeddedt/embeddium/impl/world/cloned/ChunkRenderContext;)V")
                                && p.hasMethod(biomeSlice, "getBiome", "(III)Lnet/minecraft/core/Holder;")
                                && p.hasField(biomeColorCache, "biomeData",
                                "Lorg/embeddedt/embeddium/impl/world/biome/BiomeSlice;")
                                && p.hasField(biomeColorCache, "populateStamp", "J")
                                && p.hasField(biomeColorCache, "minX", "I")
                                && p.hasField(biomeColorCache, "minZ", "I")
                                && p.hasMethod(biomeColorCache, "getColor",
                                "(Lnet/minecraft/world/level/ColorResolver;III)I"))
                .mixin("ChunkMeshingZeroCirMixin", ChunkMeshingCirPatcher.PROPERTY,
                        ChunkMeshingCirPatcher::matchesMeshingTask)
                .mixin("FluidRendererZeroAllocMixin", ChunkMeshingCirPatcher.PROPERTY,
                        ChunkMeshingCirPatcher::matchesFluidRenderer)
                .build();
    }

    static MixinModule etf() {
        return MixinModule.forMod("entity_texture_features", "etf", "Entity Texture Features", "entity_texture_features")
                .anchors("traben.entity_texture_features.utils.ETFUtils2", "traben.entity_texture_features.ETFApi")
                .group(List.of("EtfAllocFixMixin"),
                        "stannum.etfAllocFix", p ->
                        matchesBody(p, "traben.entity_texture_features.utils.ETFUtils2", "res",
                                        "412ad2a41915cd1324c4fd7e8865cc60dda040ffdd1e8ac6b825e1e46fec20c1"))
                .group(List.of("EtfTranslationKeyMixin"),
                        "stannum.etfAllocFix", p ->
                        matchesBody(p, "traben.entity_texture_features.ETFApi", "getBlockEntityTypeToTranslationKey",
                                        "26e188c076d5603fb132dbdfca43016dafd720c69b15add7970df5a1403289b2"))
                .build();
    }

    static MixinModule physicsMod() {
        return MixinModule.forMod("physicsmod", "embeddium", "Physics Mod", "physicsmod")
                .anchors("net.diebuddies.mixins.sodium.MixinQuad")
                .mixin("PhysicsModelVertexCallbackMixin", "stannum.physicsVertexCallback",
                        PhysicsVertexCallbackPatcher::matches)
                .build();
    }

    static MixinModule irisTerrain() {
        String order = "net.irisshaders.batchedentityrendering.impl.ordering.GraphTranslucencyRenderOrderManager";
        String graph = "de/odysseus/ithaka/digraph/";
        String fas = graph + "util/fas/";
        return MixinModule.forMod("iris", "iris", "Iris", "iris")
                .anchors("net.irisshaders.iris.vertices.sodium.terrain.XHFPTerrainVertex")
                .group(List.of("IrisNormalAccess",
                        "ChunkMeshBufferBuilderXhfpMixin"),
                        "stannum.xhfpTerrainBatch", p ->
                        p.hasClass("net.caffeinemc.mods.sodium.client.render.chunk.vertex.builder.ChunkMeshBufferBuilder")
                                && matchesBody(p, "net.irisshaders.iris.vertices.sodium.terrain.XHFPTerrainVertex", "write,computeTangentForQuad",
                                        "f7a94def48634484434f224e246dbf63a948841f87e8a53f4063d3453729ca94")
                                && matchesBody(p, "net.irisshaders.iris.vertices.NormalHelper", "encodeNormalTangent,packDiamondByte,encodeNormal",
                                        "715350b0ef3c0fddb71f58b1e27dbc8009b00574131efafe9366839a52e25308"))
                .mixin("oculus.ExtendedShaderDeoptMixin", OculusShaderDeoptPatcher.EXTENDED_SHADER_PROPERTY,
                        OculusShaderDeoptPatcher::matchesExtendedShader)
                .mixin("oculus.FinalPassBarrierMixin", "stannum.finalPassBarrier", FinalPassBarrierPatcher::matches)
                .mixin("oculus.OculusBooleanStateZeroCiMixin", BooleanStateCirPatcher.PROPERTY, BooleanStateCirPatcher::matches)
                .mixin("oculus.RenderOrderMixin", "stannum.fastEdgelessRenderOrder", p ->
                        p.methodCallsOnce(order, "getRenderOrder", "()Ljava/util/List;", fas + "FeedbackArcSetProvider",
                                "getFeedbackArcSet", "(L" + graph + "Digraph;L" + graph + "EdgeWeights;L" + fas
                                        + "FeedbackArcSetPolicy;)L" + fas + "FeedbackArcSet;")
                                && p.methodCallsOnce(order, "getRenderOrder", "()Ljava/util/List;",
                                graph + "Digraphs", "toposort", "(L" + graph + "Digraph;Z)Ljava/util/List;")
                                && p.methodCallsOnce(graph.replace('/', '.') + "Digraphs", "toposort",
                                "(L" + graph + "Digraph;Z)Ljava/util/List;", "java/util/Collections", "reverse", "(Ljava/util/List;)V"))
                .mixin("oculus.ProgramUniformsDeoptMixin", OculusShaderDeoptPatcher.PROGRAM_UNIFORMS_PROPERTY,
                        OculusShaderDeoptPatcher::matchesProgramUniforms)
                .group(List.of("OuterWrappedRenderTypeCacheMixin"),
                        "stannum.etfAllocFix", p ->
                        p.hasClass("net.irisshaders.batchedentityrendering.impl.wrappers.TaggingRenderTypeWrapper")
                                && matchesBody(p, "net.irisshaders.iris.layer.OuterWrappedRenderType", "wrapExactlyOnce,<init>",
                                        "90e1effa1f38bb8138a2d5d94f37012e425ecdc666395c242b3f246768c2db05"))
                .group(List.of("ShadowPlaneOrderMixin"),
                        "stannum.shadowPlaneOrder", p ->
                        matchesBody(p, "net.irisshaders.iris.shadows.frustum.advanced.AdvancedShadowCullingFrustum", "testSection,testSectionExpanded,checkCornerVisibilityBool",
                                        "ce50658381b572a9f6c5e3c2136cdf7b96a2b7ebb539be577f7154f7e029bebd"))
                .group(List.of("IrisQuadSortingBufferMixin",
                        "IrisSegmentQuadSortingMixin"),
                        "stannum.irisQuadCenterScratch", p ->
                        matchesBody(p, "net.irisshaders.batchedentityrendering.impl.SegmentedBufferBuilder", "lambda$getSegments$2",
                                        "dda79b8eaf6c77ba51f58131e03062506e34202b22fe7220ed8d0c87a775a754")
                                && matchesBody(p, "com.mojang.blaze3d.vertex.MeshData", "sortQuads,unpackQuadCentroids",
                                        "6e9d6ecf90af711db2771c388d173e222d7c117beb47d995b2027423d6b58693")
                                && matchesBody(p, "com.mojang.blaze3d.vertex.MeshData$SortState", "buildSortedIndexBuffer",
                                        "c84050e4d7516f44b176357ff33b184ea120ccfe35d2c6db769a61b90b60ebf2"))
                .build();
    }
}
