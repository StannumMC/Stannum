package io.github.stannummc.stannum.engine;

import io.github.stannummc.stannum.compat.CagedMobsShadowCompat;
import io.github.stannummc.stannum.compat.EmfEtfCacheCompat;
import io.github.stannummc.stannum.compat.YsmInventoryPreview;
import io.github.stannummc.stannum.compat.oculus.OculusRenderTypeCache;
import io.github.stannummc.stannum.compat.oculus.OculusRenderTypePatcher;
import io.github.stannummc.stannum.compat.oculus.OculusShaderDeoptPatcher;
import io.github.stannummc.stannum.compat.oculus.ShadowGraphReuseCompat;
import io.github.stannummc.stannum.engine.render.EmfEtfCachePatcher;
import io.github.stannummc.stannum.engine.render.FinalPassBarrierPatcher;
import io.github.stannummc.stannum.engine.render.ShadowGraphReusePatcher;
import io.github.stannummc.stannum.engine.render.ShadowPlaneOrderPatcher;
import io.github.stannummc.stannum.engine.render.SubtleEffectsPatcher;
import io.github.stannummc.stannum.engine.render.WhitelistLogPatcher;
import io.github.stannummc.stannum.engine.terrain.ChunkMeshingCirPatcher;
import io.github.stannummc.stannum.engine.terrain.DirectQuadSortPatcher;
import io.github.stannummc.stannum.engine.terrain.EmbeddiumQuadSortPatcher;
import io.github.stannummc.stannum.engine.terrain.IrisQuadSortingPatcher;
import io.github.stannummc.stannum.engine.terrain.TerrainDrawCommandsPatcher;
import io.github.stannummc.stannum.engine.terrain.TerrainQueuePatcher;
import io.github.stannummc.stannum.engine.terrain.XhfpTerrainBatchPatcher;
import io.github.stannummc.stannum.natives.NativeKernels;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.LdcInsnNode;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;

final class RenderMixinModules {
    private RenderMixinModules() {}

    static MixinModule embeddium() {
        String builder = "me.jellysquid.mods.sodium.client.render.chunk.compile.executor.ChunkBuilder";
        String collector = "me.jellysquid.mods.sodium.client.render.chunk.compile.executor.ChunkJobCollector";
        String section = "me.jellysquid.mods.sodium.client.render.chunk.RenderSection";
        String sectionInfo = "Lme/jellysquid/mods/sodium/client/render/chunk/data/BuiltSectionInfo;";
        String sprite = "Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;";
        String submit = "(Lme/jellysquid/mods/sodium/client/render/chunk/compile/executor/ChunkJobCollector;"
                + "Lme/jellysquid/mods/sodium/client/render/chunk/ChunkUpdateType;)V";
        String sectionMgr = "me.jellysquid.mods.sodium.client.render.chunk.RenderSectionManager";
        String chunkRenderList = "me.jellysquid.mods.sodium.client.render.chunk.lists.ChunkRenderList";
        String clonedCache = "me.jellysquid.mods.sodium.client.world.cloned.ClonedChunkSectionCache";
        String clonedSection = "me.jellysquid.mods.sodium.client.world.cloned.ClonedChunkSection";
        String biomeSlice = "me.jellysquid.mods.sodium.client.world.biome.BiomeSlice";
        String biomeColorCache = "me.jellysquid.mods.sodium.client.world.biome.BiomeColorCache";
        String regionMgr = "me.jellysquid.mods.sodium.client.render.chunk.region.RenderRegionManager";
        String deviceRes = "me.jellysquid.mods.sodium.client.render.chunk.region.RenderRegion$DeviceResources";
        String meshingTask = "me.jellysquid.mods.sodium.client.render.chunk.compile.tasks.ChunkBuilderMeshingTask";
        String sodiumBuffer = "me.jellysquid.mods.sodium.client.render.vertex.buffer.SodiumBufferBuilder";
        String worldSlice = "me.jellysquid.mods.sodium.client.world.WorldSlice";

        return MixinModule.forMod("embeddium", "embeddium", "Embeddium", "embeddium")
                .anchors(sectionMgr, builder)
                .mixin("TerrainDrawCommandsMixin", "stannum.sparseTerrainCommands", TerrainDrawCommandsPatcher::matches)
                .mixin("EmbeddiumQuadSortScratchMixin", EmbeddiumQuadSortPatcher.PROPERTY,
                        EmbeddiumQuadSortPatcher::matchesImmediate)
                .mixin("EmbeddiumChunkQuadSortScratchMixin", EmbeddiumQuadSortPatcher.PROPERTY,
                        EmbeddiumQuadSortPatcher::matchesChunks)
                .mixin("NativeMeshUnpackMixin", List.of("stannum.native", "stannum.nativeMeshUnpack"),
                        p -> NativeKernels.hasBundledNativeLibrary() && NativeKernelPatcher.matchesMesh(p))
                .group(List.of("TerrainOcclusionQueueMixin", "TerrainWriteQueueMixin"), TerrainQueuePatcher.PROPERTY,
                        TerrainQueuePatcher::matches)
                .mixin("PhysicsModelVertexCallbackMixin", "stannum.physicsVertexCallbacks",
                        PhysicsVertexCallbackPatcher::matches)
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
                .mixin("TerrainSpriteSchedulingMixin", p ->
                        p.hasMethod("org.embeddedt.embeddium.impl.render.chunk.compile.GlobalChunkBuildContext",
                                "get", "()Lme/jellysquid/mods/sodium/client/render/chunk/compile/ChunkBuildContext;")
                                && p.hasMethod("me.jellysquid.mods.sodium.client.render.texture.SpriteContentsExtended",
                                "sodium$isActive", "()Z")
                                && p.hasField(sectionMgr, "renderLists",
                                "Lme/jellysquid/mods/sodium/client/render/chunk/lists/SortedRenderLists;")
                                && p.hasMethod(chunkRenderList, "getSectionsWithSpritesCount", "()I")
                                && p.hasMethod(sectionMgr, "resetRenderLists", "()V")
                                && p.hasMethod(sectionMgr, "updateSectionInfo",
                                "(Lme/jellysquid/mods/sodium/client/render/chunk/RenderSection;" + sectionInfo + ")V")
                                && p.methodCallsOnce(sectionMgr, "tickVisibleRenders", "()V", section,
                                "getAnimatedSprites", "()[" + sprite)
                                && p.methodCallsOnce(sectionMgr, "tickVisibleRenders", "()V",
                                "me.jellysquid.mods.sodium.client.render.texture.SpriteUtil",
                                "markSpriteActive", "(" + sprite + ")V"))
                .mixin("RenderSectionSpriteMixin", p -> p.hasMethod(section, "setInfo", "(" + sectionInfo + ")V"))
                .mixin("ClonedSectionExpiryMixin", p ->
                        p.hasField(clonedCache, "MAX_CACHE_DURATION", "J")
                                && p.hasField(clonedCache, "positionToEntry",
                                "Lit/unimi/dsi/fastutil/longs/Long2ReferenceLinkedOpenHashMap;")
                                && p.hasField(clonedCache, "time", "J")
                                && p.methodHasIntConstant(clonedCache, "acquire", null, 512)
                                && p.hasMethod(clonedCache, "cleanup", "()V"))
                .mixin("SingleMeshUploadMixin", "stannum.singleMeshUpload", p ->
                        p.hasMethod(regionMgr, "uploadMeshes",
                                "(Lme/jellysquid/mods/sodium/client/gl/device/CommandList;Ljava/util/Collection;)V")
                                && p.hasMethod(regionMgr, "uploadMeshes",
                                "(Lme/jellysquid/mods/sodium/client/gl/device/CommandList;"
                                        + "Lme/jellysquid/mods/sodium/client/render/chunk/region/RenderRegion;"
                                        + "Ljava/util/Collection;)V")
                                && p.hasMethod(regionMgr, "uploadResorts",
                                "(Lme/jellysquid/mods/sodium/client/gl/device/CommandList;"
                                        + "Lme/jellysquid/mods/sodium/client/render/chunk/region/RenderRegion;"
                                        + "Ljava/util/Collection;)V"))
                .mixin("RenderRegionCapacityMixin", p ->
                        p.methodHasIntConstant(deviceRes, "<init>", null, 193536)
                                && p.methodHasIntConstant(deviceRes, "<init>", null, 145152))
                .mixin("ChunkMeshingRenderTypesMixin", "stannum.fastMeshingRenderTypes", p ->
                        p.methodCalls(meshingTask, "execute",
                                "(Lme/jellysquid/mods/sodium/client/render/chunk/compile/ChunkBuildContext;"
                                        + "Lme/jellysquid/mods/sodium/client/util/task/CancellationToken;)"
                                        + "Lme/jellysquid/mods/sodium/client/render/chunk/compile/ChunkBuildOutput;",
                                "net/minecraftforge/client/ChunkRenderTypeSet",
                                "iterator", "()Ljava/util/Iterator;"))
                .mixin("TacZSodiumConsumerAccess", p ->
                        p.hasField(sodiumBuffer, "writtenAttributes", "I"))
                .mixin("WorldSliceLookup", p ->
                        p.hasMethod(worldSlice, "getBlockState",
                                "(III)Lnet/minecraft/world/level/block/state/BlockState;"))
                .mixin("WorldSliceLeafLineMixin", "stannum.cullLessLeavesDirect", p ->
                        p.hasClass("dev.isxander.culllessleaves.CullLessLeaves")
                                && p.hasField(worldSlice, "SECTION_ARRAY_LENGTH", "I")
                                && p.hasField(worldSlice, "BLOCK_ARRAY_LENGTH", "I")
                                && p.hasField(worldSlice, "blockArrays", "[[Lnet/minecraft/world/level/block/state/BlockState;")
                                && p.hasField(worldSlice, "originX", "I")
                                && p.hasField(worldSlice, "originY", "I")
                                && p.hasField(worldSlice, "originZ", "I"))
                .mixin("ShadowTranslucencySkipMixin", "stannum.skipShadowTranslucency",
                        p -> p.hasMethod(sectionMgr, "checkTranslucencyChange", "()V"))
                .mixin("ClonedSectionBlockEntitiesMixin", p ->
                        p.hasMethod(clonedSection, "copyBlockEntities",
                                "(Lnet/minecraft/world/level/chunk/LevelChunk;Lnet/minecraft/core/SectionPos;)"
                                        + "Lit/unimi/dsi/fastutil/ints/Int2ReferenceMap;")
                                && p.hasMethod(worldSlice, "getLocalBlockIndex", "(III)I"))
                .group(List.of("BiomeSliceUniformMixin", "BiomeColorCacheUniformMixin"), p ->
                        p.hasField(biomeSlice, "biomes", "[Lnet/minecraft/core/Holder;")
                                && p.methodCallsOnce(biomeSlice, "update",
                                "(Lnet/minecraft/client/multiplayer/ClientLevel;"
                                        + "Lme/jellysquid/mods/sodium/client/world/cloned/ChunkRenderContext;)V",
                                biomeSlice, "copyBiomeData",
                                "(Lnet/minecraft/world/level/Level;"
                                        + "Lme/jellysquid/mods/sodium/client/world/cloned/ChunkRenderContext;)V")
                                && p.hasMethod(biomeSlice, "getBiome", "(III)Lnet/minecraft/core/Holder;")
                                && p.hasField(biomeColorCache, "biomeData",
                                "Lme/jellysquid/mods/sodium/client/world/biome/BiomeSlice;")
                                && p.hasField(biomeColorCache, "populateStamp", "J")
                                && p.hasField(biomeColorCache, "minX", "I")
                                && p.hasField(biomeColorCache, "minZ", "I")
                                && p.hasMethod(biomeColorCache, "getColor",
                                "(Lnet/minecraft/world/level/ColorResolver;III)I"))
                .mixin("ChunkMeshingZeroCirMixin", ChunkMeshingCirPatcher.PROPERTY,
                        ChunkMeshingCirPatcher::matchesMeshingTask)
                .mixin("FluidRendererZeroAllocMixin", ChunkMeshingCirPatcher.PROPERTY,
                        ChunkMeshingCirPatcher::matchesFluidRenderer)
                .mixin("ChunkMeshBufferBuilderXhfpMixin",
                        List.of(XhfpTerrainBatchPatcher.PROPERTY, "stannum.mod.oculus", "stannum.module.oculus"),
                        p -> NativeKernels.hasBundledNativeLibrary() && XhfpTerrainBatchPatcher.matches(p))
                .mixin("ChunkBufferSorterDirectMixin", DirectQuadSortPatcher.PROPERTY,
                        p -> NativeKernels.hasBundledNativeLibrary() && DirectQuadSortPatcher.matches(p))
                .build();
    }

    static MixinModule embeddiumPlus() {
        String fastModels = "me.srrapero720.embeddiumplus.foundation.fastmodels.FastModels";
        String chlorideBlocks = "me.srrapero720.chloride.impl.FastBlocks";

        return MixinModule.forMod("embeddiumplus", "embeddiumplus", "Embeddium++ / Chloride",
                        "embeddiumplus", "chloride")
                .anchors(fastModels, "me.srrapero720.embeddiumplus.EmbeddiumPlus",
                        chlorideBlocks, "me.srrapero720.chloride.Chloride")
                .mixin("EmbeddiumPlusFastModelsMixin", p ->
                        p.hasMethod(fastModels, "canUseOnChests", "()Z"))
                .mixin("EmbeddiumPlusWhitelistLogMixin", WhitelistLogPatcher.PROPERTY, WhitelistLogPatcher::matches)
                .mixin("ChlorideFastBlocksMixin", p ->
                        p.resolveMethod(chlorideBlocks, "canUseOnChests", "()Z", method -> {
                            // Chloride 2 caches its own policy. Only replace the old uncached check.
                            var body = BytecodeInstructions.of(method);
                            return method.name.equals("canUseOnChests")
                                    && (method.access & Opcodes.ACC_STATIC) != 0 && method.tryCatchBlocks.isEmpty()
                                    && body.code().length == 7
                                    && body.matches(0, List.of(
                                            node -> node instanceof LdcInsnNode ldc && "enhancedblockentities".equals(ldc.cst),
                                            member(Opcodes.INVOKESTATIC, "me/srrapero720/chloride/Chloride",
                                                    "installed", "(Ljava/lang/String;)Z"),
                                            opcode(Opcodes.IFNE)))
                                    && body.matches(3, List.of(opcode(Opcodes.ICONST_1), opcode(Opcodes.GOTO)))
                                    && body.code()[5].getOpcode() == Opcodes.ICONST_0
                                    && body.code()[6].getOpcode() == Opcodes.IRETURN
                                    && body.jumpsTo(2, 5) && body.jumpsTo(4, 6);
                        }) != null)
                .build();
    }

    static MixinModule oculus() {
        String order = "net.irisshaders.batchedentityrendering.impl.ordering.GraphTranslucencyRenderOrderManager";
        String graph = "de/odysseus/ithaka/digraph/";
        String fas = graph + "util/fas/";
        return MixinModule.forMod("oculus", "oculus", "Oculus / Mekalus", "oculus", "iris")
                .anchors(OculusShaderDeoptPatcher.EXTENDED_SHADER,
                        OculusShaderDeoptPatcher.PROGRAM_UNIFORMS,
                        OculusRenderTypePatcher.WORLD_RENDERING_SETTINGS)
                .mixin("ExtendedShaderDeoptMixin", OculusShaderDeoptPatcher.EXTENDED_SHADER_PROPERTY,
                        OculusShaderDeoptPatcher::matchesExtendedShader)
                .mixin("ShadowPlaneOrderMixin", "stannum.shadowPlaneOrder", ShadowPlaneOrderPatcher::matches)
                .mixin("FinalPassBarrierMixin", "stannum.finalPassBarrier",
                        FinalPassBarrierPatcher::matches)
                .group(List.of("IrisQuadSortingBufferMixin", "IrisSegmentQuadSortingMixin"),
                        IrisQuadSortingPatcher.PROPERTY, IrisQuadSortingPatcher::matches)
                .mixin("RenderOrderMixin", "stannum.fastEdgelessRenderOrder", p ->
                        p.methodCallsOnce(order, "getRenderOrder", "()Ljava/util/List;", fas + "FeedbackArcSetProvider",
                                "getFeedbackArcSet", "(L" + graph + "Digraph;L" + graph + "EdgeWeights;L" + fas
                                        + "FeedbackArcSetPolicy;)L" + fas + "FeedbackArcSet;")
                                && p.methodCallsOnce(order, "getRenderOrder", "()Ljava/util/List;",
                                graph + "Digraphs", "toposort", "(L" + graph + "Digraph;Z)Ljava/util/List;")
                                && p.methodCallsOnce(graph.replace('/', '.') + "Digraphs", "toposort",
                                "(L" + graph + "Digraph;Z)Ljava/util/List;", "java/util/Collections", "reverse", "(Ljava/util/List;)V"))
                .mixin("ProgramUniformsDeoptMixin", OculusShaderDeoptPatcher.PROGRAM_UNIFORMS_PROPERTY,
                        OculusShaderDeoptPatcher::matchesProgramUniforms)
                .mixin("WorldRenderingSettingsCacheMixin", OculusRenderTypeCache.PROPERTY,
                        p -> OculusRenderTypePatcher.matchesMeshingTask(p)
                                || OculusRenderTypePatcher.matchesItemBlockRenderTypes(p))
                .mixin("OculusMeshingRenderTypesMixin", OculusRenderTypeCache.PROPERTY,
                        OculusRenderTypePatcher::matchesMeshingTask)
                .mixin("OculusItemBlockRenderTypesMixin", OculusRenderTypeCache.PROPERTY,
                        OculusRenderTypePatcher::matchesItemBlockRenderTypes)
                .mixin("ShadowGraphReuseMixin", ShadowGraphReuseCompat.REUSE_PROPERTY,
                        ShadowGraphReusePatcher::matches)
                .mixin("ShadowBerDistanceMixin", CagedMobsShadowCompat.SHADOW_BER_DIST_PROPERTY,
                        CagedMobsShadowPatcher::matchesShadowBerDistance)
                .mixin("OuterWrappedRenderTypeCacheMixin", EmfEtfCacheCompat.ETF_ALLOC_FIX_PROPERTY,
                        EmfEtfCachePatcher::matchesOuterWrapped)
                .mixin("OculusBooleanStateZeroCiMixin", BooleanStateCirPatcher.PROPERTY,
                        BooleanStateCirPatcher::matches)
                .mixin("XhfpTerrainVertexBatchMixin",
                        List.of(XhfpTerrainBatchPatcher.PROPERTY, "stannum.mod.embeddium", "stannum.module.embeddium"),
                        p -> NativeKernels.hasBundledNativeLibrary() && XhfpTerrainBatchPatcher.matches(p))
                .build();
    }

    static MixinModule cullLessLeaves() {
        String cullLeaves = "dev.isxander.culllessleaves.CullLessLeaves";
        String config = "dev.isxander.culllessleaves.config.CullLessLeavesConfig";
        String options = "me.jellysquid.mods.sodium.client.gui.SodiumGameOptions";
        String optionsDescriptor = "Lme/jellysquid/mods/sodium/client/gui/SodiumGameOptions";

        return MixinModule.forMod("culllessleaves", "culllessleaves", "CullLessLeaves", "culllessleaves")
                .aliasProperty("stannum.module.mod_compat")
                .anchors(cullLeaves)
                .mixin("CullLessLeavesSliceMixin", p ->
                        p.hasMethod("dev.isxander.culllessleaves.compat.Compat", "isFancyLeaves", "()Z")
                                && p.hasMethod(cullLeaves, "shouldCullSide",
                                "(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;"
                                        + "Lnet/minecraft/core/Direction;)Z")
                                && p.hasMethod(cullLeaves, "getConfig",
                                "()Ldev/isxander/culllessleaves/config/CullLessLeavesConfig;")
                                && p.hasField(config, "depth", "I")
                                && p.hasMethod("me.jellysquid.mods.sodium.client.SodiumClientMod", "options",
                                "()" + optionsDescriptor + ";")
                                && p.hasField(options, "quality", optionsDescriptor + "$QualitySettings;")
                                && p.hasField(options + "$QualitySettings", "leavesQuality",
                                optionsDescriptor + "$GraphicsQuality;")
                                && p.hasMethod(options + "$GraphicsQuality", "isFancy", "(Lnet/minecraft/client/GraphicsStatus;)Z")
                                && p.hasMethod("me.jellysquid.mods.sodium.client.world.WorldSlice", "getBlockState",
                                "(III)Lnet/minecraft/world/level/block/state/BlockState;"))
                .build();
    }

    static MixinModule flerovium() {
        String frustum = "com.moepus.flerovium.functions.Chunk.FastSimpleFrustum";

        return MixinModule.forMod("flerovium", "flerovium", "Flerovium", "flerovium")
                .aliasProperty("stannum.module.mod_compat")
                .anchors(frustum, "com.moepus.flerovium.Flerovium")
                .mixin("FleroviumFrustumMixin", "stannum.fleroviumFastFrustumPlanes", p ->
                        p.hasField("org.joml.FrustumIntersection", "planes", "[Lorg/joml/Vector4f;")
                                && p.methodCalls(frustum, "getFrustumPlanes",
                                "(Ljava/lang/Object;)[Lorg/joml/Vector4f;",
                                "java/lang/Class", "getDeclaredField",
                                "(Ljava/lang/String;)Ljava/lang/reflect/Field;"))
                .build();
    }

    static MixinModule emf() {
        return MixinModule.forMod("entity_model_features", "emf", "Entity Model Features", "entity_model_features")
                .anchors(EmfEtfCachePatcher.EMF_MIXIN_BLOCK_ENTITY)
                .mixin("EmfTypeStringCacheMixin", EmfEtfCacheCompat.EMF_TYPE_CACHE_PROPERTY,
                        EmfEtfCachePatcher::matchesEmf)
                .build();
    }

    static MixinModule etf() {
        return MixinModule.forMod("entity_texture_features", "etf", "Entity Texture Features", "entity_texture_features")
                .anchors(EmfEtfCachePatcher.ETF_UTILS2, EmfEtfCachePatcher.ETF_API)
                .mixin("EtfAllocFixMixin", EmfEtfCacheCompat.ETF_ALLOC_FIX_PROPERTY,
                        EmfEtfCachePatcher::matchesEtf)
                .build();
    }

    static MixinModule geckolib() {
        return MixinModule.forMod("geckolib", "geckolib", "GeckoLib", "geckolib")
                .anchors(GeckoLibArenaPatcher.TARGET)
                .mixin("GeoRendererArenaMixin", GeckoLibArenaPatcher.PROPERTY,
                        p -> NativeKernels.hasBundledNativeLibrary() && GeckoLibArenaPatcher.matches(p))
                .build();
    }

    static MixinModule subtleEffects() {
        return MixinModule.forMod("subtle_effects", "subtleeffects", "Subtle Effects", "subtle_effects")
                .anchors(SubtleEffectsPatcher.COMMON_LOGIC, SubtleEffectsPatcher.UTIL)
                .mixin("SubtleEffectsCommonLogicMixin", SubtleEffectsPatcher.PROPERTY,
                        SubtleEffectsPatcher::matchesCommonMixinLogic)
                .mixin("SubtleEffectsUtilMixin", SubtleEffectsPatcher.PROPERTY,
                        SubtleEffectsPatcher::matchesUtil)
                .mixin("SubtleEffectsParticlePassMixin", SubtleEffectsPatcher.PROPERTY,
                        SubtleEffectsPatcher::matchesParticlePass)
                .build();
    }

    static MixinModule ysm() {
        String screens = "net.minecraft.client.gui.screens.inventory.";
        String preview = "(Lnet/minecraft/client/gui/GuiGraphics;IIIFFLnet/minecraft/world/entity/LivingEntity;)V";
        String getCap2 = "(Lnet/minecraftforge/common/capabilities/Capability;"
                + "Lnet/minecraft/core/Direction;)Lnet/minecraftforge/common/util/LazyOptional;";
        String capDesc = "Lnet/minecraftforge/common/capabilities/Capability;";
        List<String> ysmProviders = List.of(
                "com.elfmcys.yesstevemodel.OO0O00oO0OOO00oOO0OoO0OO",
                "com.elfmcys.yesstevemodel.OO0ooO00OoO00o0OO0OOooO0",
                "com.elfmcys.yesstevemodel.OOOOo0O0oO0OOo0O0O0Oo0O0",
                "com.elfmcys.yesstevemodel.ooooO0o00oO0Oo0OOo0O0O0o",
                "com.elfmcys.yesstevemodel.Oo00o0OooOOo0ooOoo0oO0o0",
                "com.elfmcys.yesstevemodel.oo0OoO00oOoo000O0000o0oo",
                "com.elfmcys.yesstevemodel.O0OooOo0oOOoOoOoOooO000o",
                "com.elfmcys.yesstevemodel.O0o00oO0O0ooOOOo0oo0Oo00",
                "com.elfmcys.yesstevemodel.oOo0o0000OOOO0OooooO00oo"
        );

        return MixinModule.forMod("yes_steve_model", "ysm", "Yes Steve Model", "yes_steve_model")
                .anchors("com.elfmcys.yesstevemodel.YesSteveModel")
                .mixin("YsmCreativeInventoryMixin", "stannum.ysmCreativePreview", p ->
                        p.findMod("revelationfix") != null
                                && YsmInventoryPreview.resolveAccessors(p) != null
                                && p.hasMethod(screens + "InventoryScreen", "m_274545_", preview)
                                && p.methodCallsOnce(screens + "CreativeModeInventoryScreen",
                                "m_7286_", "(Lnet/minecraft/client/gui/GuiGraphics;FII)V",
                                Opcodes.INVOKESTATIC, screens + "InventoryScreen", "m_274545_", preview))
                .mixin("YsmCapabilityProvidersMixin", "stannum.ysmFastCapabilities", p -> {
                    for (String cls : ysmProviders) {
                        if (!p.hasField(cls, "Oo0Oo0o00O00Oo0OOoOOoooo", capDesc)
                                || !p.hasMethod(cls, "getCapability", getCap2)) {
                            return false;
                        }
                    }
                    return p.hasMethod("com.elfmcys.yesstevemodel.O0OooOo0oOOoOoOoOooO000o", "getCapability",
                            "(Lnet/minecraftforge/common/capabilities/Capability;)Lnet/minecraftforge/common/util/LazyOptional;");
                })
                .build();
    }
}
