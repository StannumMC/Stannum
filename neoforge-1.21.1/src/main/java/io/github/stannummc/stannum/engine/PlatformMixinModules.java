package io.github.stannummc.stannum.engine;

import io.github.stannummc.stannum.compat.FogColorSamplePatcher;
import io.github.stannummc.stannum.engine.render.ParticleEngineLocalRefPatcher;
import io.github.stannummc.stannum.engine.render.ParticleCallbacks;
import io.github.stannummc.stannum.engine.render.EntityRendererCullPatcher;
import io.github.stannummc.stannum.engine.render.HierarchicalModelCachePatcher;
import io.github.stannummc.stannum.engine.render.ItemModelSpanPatcher;
import io.github.stannummc.stannum.engine.render.LivingEntityRendererZeroCiPatcher;
import io.github.stannummc.stannum.engine.render.WeatherRendererPatcher;
import io.github.stannummc.stannum.engine.terrain.ChunkMeshingCirPatcher;
import io.github.stannummc.stannum.engine.terrain.EmbeddiumQuadSortPatcher;
import io.github.stannummc.stannum.engine.terrain.LightSnapshotPatcher;
import io.github.stannummc.stannum.engine.worldgen.BatchNoisePatcher;
import io.github.stannummc.stannum.engine.worldgen.FastBiomeBatchPatcher;
import io.github.stannummc.stannum.engine.worldgen.ProtoChunkHeightmapPatcher;
import io.github.stannummc.stannum.natives.NativeKernels;
import io.github.stannummc.stannum.worldgen.NoiseChunkWrapHelper;
import org.objectweb.asm.Opcodes;

import java.util.List;
import java.util.function.Predicate;

import static io.github.stannummc.stannum.engine.MixinModules.matchesBody;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.variable;

final class PlatformMixinModules {
    private PlatformMixinModules() {}

    static MixinModule minecraft() {
        String worldgenProp = "stannum.module.vanilla_worldgen";
        String chunkProp = "stannum.module.vanilla_chunk_focus";
        String clientProp = "stannum.module.vanilla_client_core";

        return MixinModule.forMod("minecraft", "vanilla", "Minecraft", "minecraft")
                .mixin("ModernUiResizeMixin", List.of(clientProp, "stannum.modernUiResizeShutdown"), p ->
                        p.findMod("modernui") != null
                                && p.hasField("icyllis.modernui.mc.UIManager", "mUiThread", "Ljava/lang/Thread;")
                                && p.methodCallsOnce("icyllis.modernui.mc.UIManager", "resize", "(II)V",
                                "icyllis.modernui.core.Handler", "post", "(Ljava/lang/Runnable;)Z"))
                .anchors("net.minecraft.world.level.Level", "net.minecraft.client.Minecraft")
                .serverGroup(List.of("RandomBlockTickMixin"), RandomBlockTickPatcher.PROPERTY, RandomBlockTickPatcher::matches)
                .serverGroup(List.of("VisibleChunkHolderLookupMixin"), "stannum.visibleChunkHolderLookup", p -> {
                    String chunkMap = "net.minecraft.server.level.ChunkMap";
                    String lookup = "it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap";
                    String mapType = "Lit/unimi/dsi/fastutil/longs/Long2ObjectLinkedOpenHashMap;";
                    String descriptor = "(J)Lnet/minecraft/server/level/ChunkHolder;";
                    return p.hasField(chunkMap, "level", "Lnet/minecraft/server/level/ServerLevel;")
                            && p.resolveMethod(chunkMap, "getVisibleChunkIfPresent", descriptor, method -> {
                        var body = BytecodeInstructions.of(method);
                        return "getVisibleChunkIfPresent".equals(method.name) && body.code().length == 6
                                && body.matches(0, List.of(
                                variable(Opcodes.ALOAD, 0),
                                member(Opcodes.GETFIELD, chunkMap, "visibleChunkMap", mapType),
                                variable(Opcodes.LLOAD, 1),
                                member(Opcodes.INVOKEVIRTUAL, lookup, "get", "(J)Ljava/lang/Object;"),
                                opcode(Opcodes.CHECKCAST),
                                opcode(Opcodes.ARETURN)));
                    }) != null
                            && p.resolveMethod(chunkMap, "promoteChunkMap", "()Z", method ->
                            "promoteChunkMap".equals(method.name)
                                    && BytecodeInstructions.of(method).matches(5, List.of(
                                    variable(Opcodes.ALOAD, 0),
                                    variable(Opcodes.ALOAD, 0),
                                    member(Opcodes.GETFIELD, chunkMap, "updatingChunkMap", mapType),
                                    member(Opcodes.INVOKEVIRTUAL, lookup, "clone", "()" + mapType),
                                    member(Opcodes.PUTFIELD, chunkMap, "visibleChunkMap", mapType)))) != null;
                })
                .group(List.of("BlockLightSnapshotMixin", "SkyLightSnapshotMixin"), LightSnapshotPatcher.PROPERTY,
                        LightSnapshotPatcher::matches)
                .mixin("ProtoChunkHeightmapMixin", "stannum.protoChunkHeightmapIteration", ProtoChunkHeightmapPatcher::matches)
                .mixin("ParticleMovementMixin", "stannum.particleCollisionTail", ParticleMovementPatcher::matches)
                .mixin("CollisionCursorMixin", "stannum.collisionCursor", CollisionCursorPatcher::matches)
                .serverGroup(List.of("EntitySectionRangeMixin"), "stannum.entitySectionRange",
                        EntitySectionRangePatcher::matches)
                .mixin("ClientFallbackBiomeMixin", worldgenProp, p ->
                        p.hasMethod("net.minecraft.client.multiplayer.ClientLevel", "getUncachedNoiseBiome",
                                "(III)Lnet/minecraft/core/Holder;"))
                .mixin("ImprovedNoisePermutationMixin", worldgenProp, p ->
                        p.hasField("net.minecraft.world.level.levelgen.synth.ImprovedNoise", "p", "[B")
                                && p.hasMethod("net.minecraft.world.level.levelgen.synth.ImprovedNoise",
                                "noise", "(DDDDD)D"))
                .optInGroup(List.of("NativePerlinNoiseMixin"),
                        List.of(worldgenProp, "stannum.native", "stannum.nativePerlin"),
                        "stannum.nativePerlinSinglePoint",
                        p -> NativeKernels.hasBundledNativeLibrary() && NativeKernelPatcher.matchesPerlin(p))
                .serverGroup(List.of("BatchNoiseChunkAccessMixin", "BatchNoiseSliceProviderMixin", "BatchNoiseMixin"),
                        BatchNoisePatcher.PROPERTY,
                        p -> NativeKernels.hasBundledNativeLibrary() && BatchNoisePatcher.matches(p))
                .mixin("BeardifierFastMixin", List.of(worldgenProp, "stannum.fastBeardifier"), p ->
                        p.hasField("net.minecraft.world.level.levelgen.Beardifier", "pieceIterator",
                                "Lit/unimi/dsi/fastutil/objects/ObjectListIterator;")
                                && p.hasField("net.minecraft.world.level.levelgen.Beardifier", "junctionIterator",
                                "Lit/unimi/dsi/fastutil/objects/ObjectListIterator;")
                                && p.hasMethod("net.minecraft.world.level.levelgen.Beardifier", "compute",
                                "(Lnet/minecraft/world/level/levelgen/DensityFunction$FunctionContext;)D"))
                .mixin("SurfaceRuleBiomeConditionMixin",
                        List.of(worldgenProp, "stannum.fastSurfaceBiomeCondition"), p ->
                        p.hasField("net.minecraft.world.level.levelgen.SurfaceRules$BiomeConditionSource",
                                "biomeNameTest", "Ljava/util/function/Predicate;")
                                && p.methodCallsOnce(
                                "net.minecraft.world.level.levelgen.SurfaceRules$BiomeConditionSource",
                                "<init>", "(Ljava/util/List;)V",
                                "java/util/Set", "copyOf", "(Ljava/util/Collection;)Ljava/util/Set;")
                                && p.methodCallsOnce(
                                "net.minecraft.world.level.levelgen.SurfaceRules$BiomeConditionSource$1BiomeCondition",
                                "compute", "()Z",
                                "net/minecraft/core/Holder", "is", "(Ljava/util/function/Predicate;)Z"))
                .mixin("FoliagePlacerFastMixin", List.of(worldgenProp, "stannum.fastFoliagePlacer"), p ->
                        p.hasMethod("net.minecraft.world.level.levelgen.feature.foliageplacers.FoliagePlacer",
                                "tryPlaceLeaf",
                                "(Lnet/minecraft/world/level/LevelSimulatedReader;"
                                        + "Lnet/minecraft/world/level/levelgen/feature/foliageplacers/FoliagePlacer$FoliageSetter;"
                                        + "Lnet/minecraft/util/RandomSource;"
                                        + "Lnet/minecraft/world/level/levelgen/feature/configurations/TreeConfiguration;"
                                        + "Lnet/minecraft/core/BlockPos;)Z")
                                && p.hasMethod("net.minecraft.server.level.WorldGenRegion", "getBlockState",
                                "(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;")
                                && p.hasField(
                                "net.minecraft.world.level.levelgen.feature.configurations.TreeConfiguration",
                                "foliageProvider",
                                "Lnet/minecraft/world/level/levelgen/feature/stateproviders/BlockStateProvider;"))
                .mixin("NoiseChunkWrapMixin", List.of(worldgenProp, "stannum.fastNoiseChunkWrap"), p ->
                        !NoiseChunkWrapHelper.isModernFixNoiseChunkEnabled(p)
                                && p.hasField("net.minecraft.world.level.levelgen.NoiseChunk",
                                "wrapped", "Ljava/util/Map;")
                                && p.hasMethod("net.minecraft.world.level.levelgen.NoiseChunk", "wrapNew",
                                "(Lnet/minecraft/world/level/levelgen/DensityFunction;)"
                                        + "Lnet/minecraft/world/level/levelgen/DensityFunction;")
                                && p.methodCallsOnce("net.minecraft.world.level.levelgen.NoiseChunk", "wrap",
                                "(Lnet/minecraft/world/level/levelgen/DensityFunction;)"
                                        + "Lnet/minecraft/world/level/levelgen/DensityFunction;",
                                "java/util/Map", "computeIfAbsent",
                                "(Ljava/lang/Object;Ljava/util/function/Function;)Ljava/lang/Object;"))
                .mixin("ChunkTaskDispatchMixin", chunkProp, p ->
                        p.hasMethod("net.minecraft.server.level.ChunkTaskPriorityQueue",
                                "acquire", "(J)Ljava/lang/Runnable;")
                                && p.hasMethod("net.minecraft.server.level.ChunkTaskPriorityQueue",
                                "lambda$pop$6", "(JLjava/util/Optional;)Lcom/mojang/datafixers/util/Either;"))
                .group(List.of("ChunkMapFocusMixin", "DistanceManagerFocusMixin", "PlayerTicketTrackerMixin",
                                "ChunkSorterFocusMixin", "ChunkQueueFocusMixin"),
                        List.of(chunkProp, "stannum.nearChunkPriority"),
                        p -> p.hasField("net.minecraft.server.level.ChunkMap", "level",
                                "Lnet/minecraft/server/level/ServerLevel;")
                                && p.hasField("net.minecraft.server.level.ChunkMap", "queueSorter",
                                "Lnet/minecraft/server/level/ChunkTaskPriorityQueueSorter;")
                                && p.hasMethod("net.minecraft.server.level.ChunkMap", "getDistanceManager",
                                "()Lnet/minecraft/server/level/DistanceManager;")
                                && p.hasMethod("net.minecraft.server.level.ChunkMap", "skipPlayer",
                                "(Lnet/minecraft/server/level/ServerPlayer;)Z")
                                && p.hasMethod("net.minecraft.server.level.ChunkMap", "tick", "()V")
                                && p.hasMethod("net.minecraft.server.level.ChunkMap", "move",
                                "(Lnet/minecraft/server/level/ServerPlayer;)V")
                                && p.hasField("net.minecraft.server.level.DistanceManager", "ticketThrottler",
                                "Lnet/minecraft/server/level/ChunkTaskPriorityQueueSorter;")
                                && p.hasField("net.minecraft.server.level.DistanceManager$PlayerTicketTracker",
                                "this$0", "Lnet/minecraft/server/level/DistanceManager;")
                                && p.methodCallsOnce("net.minecraft.server.level.DistanceManager$PlayerTicketTracker",
                                "runAllUpdates", "()V",
                                "it/unimi/dsi/fastutil/longs/LongSet", "iterator",
                                "()Lit/unimi/dsi/fastutil/longs/LongIterator;")
                                && p.hasField("net.minecraft.server.level.ChunkTaskPriorityQueueSorter",
                                "queues", "Ljava/util/Map;")
                                && p.hasField("net.minecraft.server.level.ChunkTaskPriorityQueue",
                                "taskQueue", "Ljava/util/List;")
                                && p.hasField("net.minecraft.server.level.ChunkTaskPriorityQueue",
                                "firstQueue", "I")
                                && p.hasField("net.minecraft.server.level.ChunkTaskPriorityQueue",
                                "acquired", "Lit/unimi/dsi/fastutil/longs/LongSet;")
                                && p.hasField("net.minecraft.server.level.ChunkTaskPriorityQueue",
                                "maxTasks", "I")
                                && p.hasMethod("net.minecraft.server.level.ChunkTaskPriorityQueue",
                                "hasWork", "()Z")
                                && p.hasMethod("net.minecraft.server.level.ChunkTaskPriorityQueue",
                                "lambda$pop$6", "(JLjava/util/Optional;)Lcom/mojang/datafixers/util/Either;")
                                && p.methodCallsOnce("net.minecraft.server.level.ChunkTaskPriorityQueue",
                                "pop", "()Ljava/util/stream/Stream;",
                                "it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap", "firstLongKey", "()J"))
                .mixin("VillagerNameKeyMixin", "stannum.villagerNameKeys", VillagerNameKeyPatcher::matches)
                .mixin("HierarchicalModelCacheMixin", HierarchicalModelCachePatcher.PROPERTY,
                        HierarchicalModelCachePatcher::matches)
                .mixin("ItemModelGeneratorMixin", List.of(clientProp, "stannum.fastItemModelSpans"),
                        ItemModelSpanPatcher::matches)
                .mixin("WeatherRendererMixin", List.of(clientProp, "stannum.weatherRenderReuse"),
                        WeatherRendererPatcher::matches)
                .mixin("NumericVertexSortingMixin", List.of(clientProp, EmbeddiumQuadSortPatcher.PROPERTY),
                        EmbeddiumQuadSortPatcher::matchesVanilla)
                .mixin("ItemRendererBewlrCacheMixin",
                        List.of(clientProp, "stannum.cacheCustomItemRenderers"), p ->
                        p.hasMethod("net.minecraft.client.renderer.entity.ItemRenderer", "onResourceManagerReload",
                                "(Lnet/minecraft/server/packs/resources/ResourceManager;)V")
                                && p.methodCallsOnce("net.minecraft.client.renderer.entity.ItemRenderer", "render",
                                "(Lnet/minecraft/world/item/ItemStack;"
                                        + "Lnet/minecraft/world/item/ItemDisplayContext;Z"
                                        + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                                        + "Lnet/minecraft/client/renderer/MultiBufferSource;II"
                                        + "Lnet/minecraft/client/resources/model/BakedModel;)V",
                                "net/neoforged/neoforge/client/extensions/common/IClientItemExtensions",
                                "getCustomRenderer",
                                "()Lnet/minecraft/client/renderer/BlockEntityWithoutLevelRenderer;"))
                .mixin("ModelPartReusableStreamMixin",
                        List.of(clientProp, "stannum.fastModelPartReset"), p ->
                        p.hasField("net.minecraft.client.model.geom.ModelPart", "children", "Ljava/util/Map;")
                                && p.hasMethod("net.minecraft.client.model.geom.ModelPart", "getAllParts",
                                "()Ljava/util/stream/Stream;"))
                .mixin("FogColorSampleMixin", List.of(clientProp, FogColorSamplePatcher.PROPERTY), p ->
                        p.hasMethod(FogColorSamplePatcher.TARGET_CLASS_NAME, "setupColor",
                                "(Lnet/minecraft/client/Camera;FLnet/minecraft/client/multiplayer/ClientLevel;IF)V")
                                && p.hasMethod(FogColorSamplePatcher.TARGET_CLASS_NAME, "lambda$setupColor$0",
                                "(Lnet/minecraft/client/multiplayer/ClientLevel;"
                                        + "Lnet/minecraft/world/level/biome/BiomeManager;FIII)"
                                        + "Lnet/minecraft/world/phys/Vec3;"))
                .group(List.of("PoseNormalsAccess", "TacZPoseStackAccess"),
                        "stannum.poseStackPool", p -> {
                            String pose = "com.mojang.blaze3d.vertex.PoseStack";
                            String entry = pose + "$Pose";
                            return p.hasField(pose, "poseStack", "Ljava/util/Deque;")
                                    && p.hasField(entry, "trustedNormals", "Z")
                                    && p.methodCallsOnce(pose, "pushPose", "()V", entry, "<init>",
                                    "(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;)V")
                                    && p.methodCallsOnce(pose, "popPose", "()V", "java/util/Deque",
                                    "removeLast", "()Ljava/lang/Object;");
                        })
                .mixin("PoseStackPoolMixin", "stannum.poseStackPool", p ->
                        p.findMod("embeddium") == null && p.findMod("sodium") == null
                                && p.hasField("com.mojang.blaze3d.vertex.PoseStack$Pose", "trustedNormals", "Z")
                                && p.methodCallsOnce("com.mojang.blaze3d.vertex.PoseStack", "pushPose", "()V",
                                "com.mojang.blaze3d.vertex.PoseStack$Pose", "<init>",
                                "(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;)V"))
                .mixin("VisGraphZeroAllocMixin", ChunkMeshingCirPatcher.PROPERTY,
                        ChunkMeshingCirPatcher::matchesVisGraph)
                .group(List.of("SubtleEffectsFrustumAccess", "EntityRendererZeroAllocCullMixin"),
                        EntityRendererCullPatcher.PROPERTY, p ->
                        // Both mods wrap Frustum.isVisible after postApply. The original call must remain intact.
                        p.findMod("subtle_effects") == null && p.findMod("sodium") == null
                                && EntityRendererCullPatcher.matches(p)
                                && p.hasMethod("net.minecraft.client.renderer.culling.Frustum", "cubeInFrustum", "(DDDDDD)Z"))
                .mixin("EntityBufferMixin", List.of("stannum.native", "stannum.nativeEntityArena"), p -> {
                    String builder = "com.mojang.blaze3d.vertex.BufferBuilder";
                    return (p.findMod("tacz") != null || p.findMod("geckolib") != null
                            || p.findMod("lionfishapi") != null || p.findMod("mowziesmobs") != null
                            || p.findMod("touhou_little_maid") != null)
                            && p.findMod("acceleratedrendering") == null && p.findMod("physicsmod") == null
                            && NativeKernels.hasBundledNativeLibrary()
                            && p.hasField(builder, "buffer", "Lcom/mojang/blaze3d/vertex/ByteBufferBuilder;")
                            && p.hasField(builder, "building", "Z") && p.hasField(builder, "vertexPointer", "J")
                            && p.hasField(builder, "format", "Lcom/mojang/blaze3d/vertex/VertexFormat;")
                            && p.hasField(builder, "mode", "Lcom/mojang/blaze3d/vertex/VertexFormat$Mode;")
                            && p.hasField(builder, "vertices", "I") && p.hasField(builder, "vertexSize", "I")
                            && p.hasField(builder, "elementsToFill", "I")
                            && p.methodCallsOnce(builder, "beginVertex", "()J",
                            "com.mojang.blaze3d.vertex.ByteBufferBuilder", "reserve", "(I)J");
                })
                .mixin("LivingEntityRendererZeroCiMixin", LivingEntityRendererZeroCiPatcher.PROPERTY,
                        LivingEntityRendererZeroCiPatcher::matches)
                .mixin("WorldGenRegionBiomeMixin", List.of(worldgenProp, "stannum.worldGenRegionBiomeCache"), p ->
                        !p.hasMethod("net.minecraft.server.level.WorldGenRegion", "getNoiseBiome",
                                "(III)Lnet/minecraft/core/Holder;")
                                && p.hasMethod("net.minecraft.world.level.LevelReader", "getNoiseBiome",
                                "(III)Lnet/minecraft/core/Holder;")
                                && p.hasMethod("net.minecraft.server.level.WorldGenRegion", "getChunk",
                                "(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)"
                                        + "Lnet/minecraft/world/level/chunk/ChunkAccess;")
                                && p.hasMethod("net.minecraft.server.level.WorldGenRegion", "getUncachedNoiseBiome",
                                "(III)Lnet/minecraft/core/Holder;"))
                .mixin("VertexMultiConsumerDoubleAccess", List.of("stannum.native", "stannum.nativeEntityArena"), p -> {
                    String target = "com.mojang.blaze3d.vertex.VertexMultiConsumer$Double";
                    String consumer = "Lcom/mojang/blaze3d/vertex/VertexConsumer;";
                    return p.hasField(target, "first", consumer) && p.hasField(target, "second", consumer)
                            && p.methodCalls(target, "addVertex", "(FFFIFFIIFFF)V",
                                    "com/mojang/blaze3d/vertex/VertexConsumer", "addVertex", "(FFFIFFIIFFF)V");
                })
                .group(List.of("ShaderVertexTailMixin"),
                        List.of("stannum.shaderEntityVertexTail", "stannum.nativeEntityArena"), p ->
                        matchesBody(p, "net.irisshaders.iris.mixin.vertices.MixinBufferBuilder", "iris$extendFormat,injectMidBlock,iris$beforeNext,fillExtendedData",
                                        "582ec5f332d3db35d95b6cfb7f358c990b9e824d724699c7fbb04a1f443263c4")
                                && matchesBody(p, "net.irisshaders.iris.vertices.IrisVertexFormats", "<clinit>",
                                        "cbfa9ad0060dd335fe353def4b62f70320ea2b31f7f95908b27cde2d7d62f539"))
                .mixin("ParticleEngineZeroLocalRefMixin", ParticleEngineLocalRefPatcher.PROPERTY,
                        ParticleEngineLocalRefPatcher::matches)
                .mixin("SingleQuadParticleZeroCiMixin", "stannum.singleQuadParticleZeroCi", ParticleCallbacks::matches)
                .build();
    }

    static MixinModule modernfix() {
        String cacheEngine = "org.embeddedt.modernfix.resources.PackResourcesCacheEngine";
        String biomeGetter = "org.embeddedt.modernfix.world.gen.PositionalBiomeGetter";

        return MixinModule.forMod("modernfix", "modernfix", "ModernFix", "modernfix")
                .anchors(cacheEngine, biomeGetter)
                .serverGroup(List.of("FluidCacheEmptyMixin"), ModernFixFluidCachePatcher.PROPERTY,
                        ModernFixFluidCachePatcher::matches)
                .build();
    }

    static MixinModule noiseBoost() {
        return MixinModule.forMod("noise_boost", "noiseboost", "Noise Boost", "noise_boost")
                .anchors(FastBiomeBatchPatcher.FAST_WORLDGEN, FastBiomeBatchPatcher.FAST_BIOME_GEN)
                .serverGroup(List.of("FastBiomeBatchMixin"),
                        FastBiomeBatchPatcher.PROPERTY,
                        FastBiomeBatchPatcher::matches)
                .build();
    }
}
