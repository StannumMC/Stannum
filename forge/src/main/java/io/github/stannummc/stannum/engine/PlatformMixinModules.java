package io.github.stannummc.stannum.engine;

import io.github.stannummc.stannum.compat.BlockEntityRenderBbCompat;
import io.github.stannummc.stannum.compat.FogColorSamplePatcher;
import io.github.stannummc.stannum.engine.render.BlockEntityRenderBbPatcher;
import io.github.stannummc.stannum.engine.render.EntityRendererCullPatcher;
import io.github.stannummc.stannum.engine.render.HierarchicalModelCachePatcher;
import io.github.stannummc.stannum.engine.render.ItemModelSpanPatcher;
import io.github.stannummc.stannum.engine.render.LivingEntityRendererZeroCiPatcher;
import io.github.stannummc.stannum.engine.render.ModelPoseResetPatcher;
import io.github.stannummc.stannum.engine.render.ParticleEngineLocalRefPatcher;
import io.github.stannummc.stannum.engine.render.PoseStackPoolPatcher;
import io.github.stannummc.stannum.engine.render.ShaderVertexTailPatcher;
import io.github.stannummc.stannum.engine.render.SubtleEffectsPatcher;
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
import org.objectweb.asm.tree.InvokeDynamicInsnNode;

import java.util.List;
import java.util.function.Predicate;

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
                .serverGroup(List.of("RegionStructureScanMixin"), "stannum.regionStructureScan", p -> {
                    String storage = "net.minecraft.world.level.chunk.storage.RegionFileStorage";
                    String chunk = "Lnet/minecraft/world/level/ChunkPos;";
                    String open = "(" + chunk + ")Lnet/minecraft/world/level/chunk/storage/RegionFile;";
                    return p.hasField(storage, "f_63700_", "Ljava/nio/file/Path;")
                            && p.hasField(storage, "f_63699_",
                            "Lit/unimi/dsi/fastutil/longs/Long2ObjectLinkedOpenHashMap;")
                            && p.methodCallsOnce(storage, "m_196956_",
                            "(" + chunk + "Lnet/minecraft/nbt/StreamTagVisitor;)V", storage, "m_63711_", open)
                            && p.resolveMethod(storage, "m_63711_", open, method -> {
                                if (!method.name.equals("m_63711_")) return false;
                                for (var instruction : method.instructions) {
                                    if (instruction instanceof InvokeDynamicInsnNode concat
                                            && concat.bsm.getOwner().equals("java/lang/invoke/StringConcatFactory")
                                            && concat.desc.equals("(II)Ljava/lang/String;")
                                            && concat.bsmArgs.length == 1
                                            && "r.\u0001.\u0001.mca".equals(concat.bsmArgs[0])) {
                                        return true;
                                    }
                                }
                                return false;
                            }) != null;
                })
                .serverGroup(List.of("FireTickRuleMixin"), "stannum.fireTickRuleLookup", p -> {
                    String rules = "net.minecraft.world.level.GameRules";
                    String key = "Lnet/minecraft/world/level/GameRules$Key;";
                    String value = "Lnet/minecraft/world/level/GameRules$Value;";
                    String bool = "net/minecraft/world/level/GameRules$BooleanValue";
                    return p.hasField(rules, "f_46131_", key)
                            && p.methodCallsOnce(rules, "m_46170_", "(" + key + ")" + value,
                            "java/util/Map", "get", "(Ljava/lang/Object;)Ljava/lang/Object;")
                            && p.resolveMethod(rules, "m_46207_", "(" + key + ")Z", method -> {
                                var body = BytecodeInstructions.of(method);
                                return "m_46207_".equals(method.name) && body.code().length == 6
                                        && body.matches(0, List.of(
                                        variable(Opcodes.ALOAD, 0), variable(Opcodes.ALOAD, 1),
                                        member(Opcodes.INVOKEVIRTUAL, rules, "m_46170_", "(" + key + ")" + value),
                                        node -> node instanceof org.objectweb.asm.tree.TypeInsnNode type
                                                && type.getOpcode() == Opcodes.CHECKCAST && bool.equals(type.desc),
                                        member(Opcodes.INVOKEVIRTUAL, bool, "m_46223_", "()Z"),
                                        opcode(Opcodes.IRETURN)));
                            }) != null;
                })
                .serverGroup(List.of("VisibleChunkHolderLookupMixin"), "stannum.visibleChunkHolderLookup", p -> {
                    String chunkMap = "net.minecraft.server.level.ChunkMap";
                    String lookup = "it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap";
                    String mapType = "Lit/unimi/dsi/fastutil/longs/Long2ObjectLinkedOpenHashMap;";
                    String descriptor = "(J)Lnet/minecraft/server/level/ChunkHolder;";
                    return p.hasField(chunkMap, "f_140133_", "Lnet/minecraft/server/level/ServerLevel;")
                            && p.resolveMethod(chunkMap, "m_140327_", descriptor, method -> {
                        var body = BytecodeInstructions.of(method);
                        return "m_140327_".equals(method.name) && body.code().length == 6
                                && body.matches(0, List.of(
                                variable(Opcodes.ALOAD, 0),
                                member(Opcodes.GETFIELD, chunkMap, "f_140130_", mapType),
                                variable(Opcodes.LLOAD, 1),
                                member(Opcodes.INVOKEVIRTUAL, lookup, "get", "(J)Ljava/lang/Object;"),
                                opcode(Opcodes.CHECKCAST),
                                opcode(Opcodes.ARETURN)));
                    }) != null
                            && p.resolveMethod(chunkMap, "m_140324_", "()Z", method ->
                            "m_140324_".equals(method.name)
                                    && BytecodeInstructions.of(method).matches(5, List.of(
                                    variable(Opcodes.ALOAD, 0),
                                    variable(Opcodes.ALOAD, 0),
                                    member(Opcodes.GETFIELD, chunkMap, "f_140129_", mapType),
                                    member(Opcodes.INVOKEVIRTUAL, lookup, "clone", "()" + mapType),
                                    member(Opcodes.PUTFIELD, chunkMap, "f_140130_", mapType)))) != null;
                })
                .group(List.of("BlockLightSnapshotMixin", "SkyLightSnapshotMixin"), LightSnapshotPatcher.PROPERTY,
                        LightSnapshotPatcher::matches)
                .mixin("VillagerNameKeyMixin", "stannum.villagerNameKeys", VillagerNameKeyPatcher::matches)
                .mixin("ProtoChunkHeightmapMixin", "stannum.protoChunkHeightmapIteration", ProtoChunkHeightmapPatcher::matches)
                .mixin("ParticleMovementMixin", "stannum.particleCollisionTail", ParticleMovementPatcher::matches)
                .mixin("CollisionCursorMixin", "stannum.collisionCursor", CollisionCursorPatcher::matches)
                .serverGroup(List.of("EntitySectionRangeMixin"), "stannum.entitySectionRange",
                        EntitySectionRangePatcher::matches)
                .mixin("CubicSamplerMixin", worldgenProp, p ->
                        p.hasMethod("net.minecraft.util.CubicSampler", "m_130038_",
                                "(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/util/CubicSampler$Vec3Fetcher;)"
                                        + "Lnet/minecraft/world/phys/Vec3;"))
                .mixin("BiomeCornerLookupMixin", worldgenProp, p ->
                        p.hasField("net.minecraft.world.level.biome.BiomeManager", "f_47862_",
                                "Lnet/minecraft/world/level/biome/BiomeManager$NoiseBiomeSource;")
                                && p.hasField("net.minecraft.world.level.biome.BiomeManager", "f_47863_", "J")
                                && p.hasMethod("net.minecraft.world.level.biome.BiomeManager", "m_204214_",
                                "(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/core/Holder;"))
                .mixin("ClientFallbackBiomeMixin", worldgenProp, p ->
                        p.hasMethod("net.minecraft.client.multiplayer.ClientLevel", "m_203675_",
                                "(III)Lnet/minecraft/core/Holder;"))
                .mixin("ImprovedNoisePermutationMixin", worldgenProp, p ->
                        p.hasField("net.minecraft.world.level.levelgen.synth.ImprovedNoise", "f_75324_", "[B")
                                && p.hasMethod("net.minecraft.world.level.levelgen.synth.ImprovedNoise",
                                "m_75327_", "(DDDDD)D"))
                .optInGroup(List.of("NativePerlinNoiseMixin"),
                        List.of(worldgenProp, "stannum.native", "stannum.nativePerlin"),
                        "stannum.nativePerlinSinglePoint",
                        p -> NativeKernels.hasBundledNativeLibrary() && NativeKernelPatcher.matchesPerlin(p))
                .serverGroup(List.of("BatchNoiseChunkAccessMixin", "BatchNoiseSliceProviderMixin", "BatchNoiseMixin"),
                        BatchNoisePatcher.PROPERTY,
                        p -> NativeKernels.hasBundledNativeLibrary() && BatchNoisePatcher.matches(p))
                .mixin("UniformPalettePackingMixin", worldgenProp, p ->
                        p.hasField("net.minecraft.world.level.chunk.PalettedContainer", "f_188033_",
                                "Lnet/minecraft/world/level/chunk/PalettedContainer$Strategy;")
                                && p.hasMethod("net.minecraft.world.level.chunk.PalettedContainer", "m_198189_",
                                "([ILjava/util/function/IntUnaryOperator;)V")
                                && p.hasMethod("net.minecraft.world.level.chunk.PalettedContainer", "m_188064_", null))
                .mixin("SurfaceRuleSequenceMixin", worldgenProp, p ->
                        !NoiseChunkWrapHelper.isModernFixSequenceRuleEnabled(p)
                                && p.hasField("net.minecraft.world.level.levelgen.SurfaceRules$SequenceRule",
                                "f_189685_", "Ljava/util/List;")
                                && p.hasMethod("net.minecraft.world.level.levelgen.SurfaceRules$SequenceRule",
                                "m_183550_", "(III)Lnet/minecraft/world/level/block/state/BlockState;"))
                .mixin("BeardifierFastMixin", List.of(worldgenProp, "stannum.fastBeardifier"), p ->
                        p.hasField("net.minecraft.world.level.levelgen.Beardifier", "f_158065_",
                                "Lit/unimi/dsi/fastutil/objects/ObjectListIterator;")
                                && p.hasField("net.minecraft.world.level.levelgen.Beardifier", "f_158066_",
                                "Lit/unimi/dsi/fastutil/objects/ObjectListIterator;")
                                && p.hasMethod("net.minecraft.world.level.levelgen.Beardifier", "m_207386_",
                                "(Lnet/minecraft/world/level/levelgen/DensityFunction$FunctionContext;)D"))
                .mixin("WorldGenRegionBiomeMixin", List.of(worldgenProp, "stannum.worldGenRegionBiomeCache"), p ->
                        !p.hasMethod("net.minecraft.server.level.WorldGenRegion", "m_203495_",
                                "(III)Lnet/minecraft/core/Holder;")
                                && p.hasMethod("net.minecraft.world.level.LevelReader", "m_203495_",
                                "(III)Lnet/minecraft/core/Holder;")
                                && p.hasMethod("net.minecraft.server.level.WorldGenRegion", "m_6522_",
                                "(IILnet/minecraft/world/level/chunk/ChunkStatus;Z)"
                                        + "Lnet/minecraft/world/level/chunk/ChunkAccess;")
                                && p.hasMethod("net.minecraft.server.level.WorldGenRegion", "m_203675_",
                                "(III)Lnet/minecraft/core/Holder;"))
                .mixin("SurfaceRuleBiomeConditionMixin",
                        List.of(worldgenProp, "stannum.fastSurfaceBiomeCondition"), p ->
                        p.hasField("net.minecraft.world.level.levelgen.SurfaceRules$BiomeConditionSource",
                                "f_204618_", "Ljava/util/function/Predicate;")
                                && p.methodCallsOnce(
                                "net.minecraft.world.level.levelgen.SurfaceRules$BiomeConditionSource",
                                "<init>", "(Ljava/util/List;)V",
                                "java/util/Set", "copyOf", "(Ljava/util/Collection;)Ljava/util/Set;")
                                && p.methodCallsOnce(
                                "net.minecraft.world.level.levelgen.SurfaceRules$BiomeConditionSource$1BiomeCondition",
                                "m_183479_", "()Z",
                                "net/minecraft/core/Holder", "m_203425_", "(Ljava/util/function/Predicate;)Z"))
                .mixin("FoliagePlacerFastMixin", List.of(worldgenProp, "stannum.fastFoliagePlacer"), p ->
                        p.hasMethod("net.minecraft.world.level.levelgen.feature.foliageplacers.FoliagePlacer",
                                "m_272253_",
                                "(Lnet/minecraft/world/level/LevelSimulatedReader;"
                                        + "Lnet/minecraft/world/level/levelgen/feature/foliageplacers/FoliagePlacer$FoliageSetter;"
                                        + "Lnet/minecraft/util/RandomSource;"
                                        + "Lnet/minecraft/world/level/levelgen/feature/configurations/TreeConfiguration;"
                                        + "Lnet/minecraft/core/BlockPos;)Z")
                                && p.hasMethod("net.minecraft.server.level.WorldGenRegion", "m_8055_",
                                "(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;")
                                && p.hasField(
                                "net.minecraft.world.level.levelgen.feature.configurations.TreeConfiguration",
                                "f_161213_",
                                "Lnet/minecraft/world/level/levelgen/feature/stateproviders/BlockStateProvider;"))
                .mixin("TreeFeatureFastMixin", List.of(worldgenProp, "stannum.fastTreeFeature"), p ->
                        p.methodCallsOnce("net.minecraft.world.level.levelgen.feature.TreeFeature",
                                "m_225251_",
                                "(Lnet/minecraft/world/level/LevelAccessor;"
                                        + "Lnet/minecraft/world/level/levelgen/structure/BoundingBox;"
                                        + "Ljava/util/Set;Ljava/util/Set;Ljava/util/Set;)"
                                        + "Lnet/minecraft/world/phys/shapes/DiscreteVoxelShape;",
                                "net/minecraft/core/Direction", "values", "()[Lnet/minecraft/core/Direction;"))
                .serverGroup(List.of("BeehiveEmptyTrunkMixin"), "stannum.beehiveEmptyTrunkGuard", p -> {
                    String decorators = "net.minecraft.world.level.levelgen.feature.treedecorators.";
                    String context = decorators + "TreeDecorator$Context";
                    String positions = "()Lit/unimi/dsi/fastutil/objects/ObjectArrayList;";
                    String place = "(L" + context.replace('.', '/') + ";)V";
                    String beehive = decorators + "BeehiveDecorator";
                    return p.methodCallsOnce(beehive, "m_214187_", place, context, "m_226069_", positions)
                            && p.methodCallsOnce(beehive, "m_214187_", place, context, "m_226068_", positions)
                            && p.hasMethod(context, "m_226068_", positions);
                })
                .mixin("NoiseChunkWrapMixin", List.of(worldgenProp, "stannum.fastNoiseChunkWrap"), p ->
                        !NoiseChunkWrapHelper.isModernFixNoiseChunkEnabled(p)
                                && p.hasField("net.minecraft.world.level.levelgen.NoiseChunk",
                                "f_209161_", "Ljava/util/Map;")
                                && p.hasMethod("net.minecraft.world.level.levelgen.NoiseChunk", "m_209233_",
                                "(Lnet/minecraft/world/level/levelgen/DensityFunction;)"
                                        + "Lnet/minecraft/world/level/levelgen/DensityFunction;")
                                && p.methodCallsOnce("net.minecraft.world.level.levelgen.NoiseChunk", "m_209213_",
                                "(Lnet/minecraft/world/level/levelgen/DensityFunction;)"
                                        + "Lnet/minecraft/world/level/levelgen/DensityFunction;",
                                "java/util/Map", "computeIfAbsent",
                                "(Ljava/lang/Object;Ljava/util/function/Function;)Ljava/lang/Object;"))
                .mixin("ChunkTaskDispatchMixin", chunkProp, p ->
                        p.hasMethod("net.minecraft.server.level.ChunkTaskPriorityQueue",
                                "m_140525_", "(J)Ljava/lang/Runnable;")
                                && p.hasMethod("net.minecraft.server.level.ChunkTaskPriorityQueue",
                                "m_140527_", "(JLjava/util/Optional;)Lcom/mojang/datafixers/util/Either;"))
                .group(List.of("ChunkMapFocusMixin", "DistanceManagerFocusMixin", "PlayerTicketTrackerMixin",
                                "ChunkSorterFocusMixin", "ChunkQueueFocusMixin"),
                        List.of(chunkProp, "stannum.nearChunkPriority"),
                        p -> p.hasField("net.minecraft.server.level.ChunkMap", "f_140133_",
                                "Lnet/minecraft/server/level/ServerLevel;")
                                && p.hasField("net.minecraft.server.level.ChunkMap", "f_140141_",
                                "Lnet/minecraft/server/level/ChunkTaskPriorityQueueSorter;")
                                && p.hasMethod("net.minecraft.server.level.ChunkMap", "m_143145_",
                                "()Lnet/minecraft/server/level/DistanceManager;")
                                && p.hasMethod("net.minecraft.server.level.ChunkMap", "m_140329_",
                                "(Lnet/minecraft/server/level/ServerPlayer;)Z")
                                && p.hasMethod("net.minecraft.server.level.ChunkMap", "m_140421_", "()V")
                                && p.hasMethod("net.minecraft.server.level.ChunkMap", "m_140184_",
                                "(Lnet/minecraft/server/level/ServerPlayer;)V")
                                && p.hasField("net.minecraft.server.level.DistanceManager", "f_140766_",
                                "Lnet/minecraft/server/level/ChunkTaskPriorityQueueSorter;")
                                && p.hasField("net.minecraft.server.level.DistanceManager$PlayerTicketTracker",
                                "f_140904_", "Lnet/minecraft/server/level/DistanceManager;")
                                && p.methodCallsOnce("net.minecraft.server.level.DistanceManager$PlayerTicketTracker",
                                "m_6410_", "()V",
                                "it/unimi/dsi/fastutil/longs/LongSet", "iterator",
                                "()Lit/unimi/dsi/fastutil/longs/LongIterator;")
                                && p.hasField("net.minecraft.server.level.ChunkTaskPriorityQueueSorter",
                                "f_140550_", "Ljava/util/Map;")
                                && p.hasField("net.minecraft.server.level.ChunkTaskPriorityQueue",
                                "f_140509_", "Ljava/util/List;")
                                && p.hasField("net.minecraft.server.level.ChunkTaskPriorityQueue",
                                "f_140510_", "I")
                                && p.hasField("net.minecraft.server.level.ChunkTaskPriorityQueue",
                                "f_140512_", "Lit/unimi/dsi/fastutil/longs/LongSet;")
                                && p.hasField("net.minecraft.server.level.ChunkTaskPriorityQueue",
                                "f_140513_", "I")
                                && p.hasMethod("net.minecraft.server.level.ChunkTaskPriorityQueue",
                                "m_201908_", "()Z")
                                && p.hasMethod("net.minecraft.server.level.ChunkTaskPriorityQueue",
                                "m_140527_", "(JLjava/util/Optional;)Lcom/mojang/datafixers/util/Either;")
                                && p.methodCallsOnce("net.minecraft.server.level.ChunkTaskPriorityQueue",
                                "m_140518_", "()Ljava/util/stream/Stream;",
                                "it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap", "firstLongKey", "()J"))
                .mixin("FilePackResourcesMixin", List.of(clientProp, "stannum.zipNamespaceIndex"), p ->
                        p.hasMethod("net.minecraft.server.packs.FilePackResources", "m_8031_",
                                "(Lnet/minecraft/server/packs/PackType;Ljava/lang/String;Ljava/lang/String;"
                                        + "Lnet/minecraft/server/packs/PackResources$ResourceOutput;)V")
                                && p.hasMethod("net.minecraft.server.packs.FilePackResources", "close", "()V"))
                .mixin("ItemModelGeneratorMixin", List.of(clientProp, "stannum.fastItemModelSpans"),
                        ItemModelSpanPatcher::matches)
                .mixin("WeatherRendererMixin", List.of(clientProp, "stannum.weatherRenderReuse"),
                        WeatherRendererPatcher::matches)
                .mixin("NumericVertexSortingMixin", List.of(clientProp, EmbeddiumQuadSortPatcher.PROPERTY),
                        EmbeddiumQuadSortPatcher::matchesVanilla)
                .mixin("ShaderVertexTailMixin", List.of(clientProp, ShaderVertexTailPatcher.PROPERTY),
                        ShaderVertexTailPatcher::matches)
                .mixin("ResourceReaderBufferMixin", "stannum.compactResourceReader", p ->
                        p.methodCallsOnce("net.minecraft.server.packs.resources.Resource", "m_215508_",
                                "()Ljava/io/BufferedReader;", "java/io/BufferedReader", "<init>", "(Ljava/io/Reader;)V"))
                .mixin("AudioChannelMixin", clientProp, p ->
                        p.hasMethod("com.mojang.blaze3d.audio.Channel", "m_83656_",
                                "(Lcom/mojang/blaze3d/audio/SoundBuffer;)V")
                                && p.hasMethod("com.mojang.blaze3d.audio.Channel", "m_83665_", "()V"))
                .mixin("TacZPoseStackAccess", clientProp, p ->
                        p.hasField("com.mojang.blaze3d.vertex.PoseStack", "f_85834_", "Ljava/util/Deque;"))
                .mixin("VertexMultiConsumerDoubleAccess", clientProp, p ->
                        p.hasField("com.mojang.blaze3d.vertex.VertexMultiConsumer$Double", "f_86171_",
                                "Lcom/mojang/blaze3d/vertex/VertexConsumer;")
                                && p.hasField("com.mojang.blaze3d.vertex.VertexMultiConsumer$Double", "f_86172_",
                                "Lcom/mojang/blaze3d/vertex/VertexConsumer;"))
                .mixin("TacZModelBufferMixin", clientProp, p ->
                        p.hasClass("net.caffeinemc.mods.sodium.api.vertex.format.common.ModelVertex")
                                && p.hasField("com.mojang.blaze3d.vertex.BufferBuilder", "f_85648_", "Ljava/nio/ByteBuffer;")
                                && p.hasField("com.mojang.blaze3d.vertex.BufferBuilder", "f_85652_", "I")
                                && p.hasField("com.mojang.blaze3d.vertex.BufferBuilder", "f_85654_", "I")
                                && p.hasField("com.mojang.blaze3d.vertex.BufferBuilder", "f_85655_",
                                "Lcom/mojang/blaze3d/vertex/VertexFormatElement;")
                                && p.hasField("com.mojang.blaze3d.vertex.BufferBuilder", "f_85656_", "I")
                                && p.hasField("com.mojang.blaze3d.vertex.BufferBuilder", "f_85658_",
                                "Lcom/mojang/blaze3d/vertex/VertexFormat;")
                                && p.hasField("com.mojang.blaze3d.vertex.BufferBuilder", "f_85657_",
                                "Lcom/mojang/blaze3d/vertex/VertexFormat$Mode;")
                                && p.hasField("com.mojang.blaze3d.vertex.BufferBuilder", "f_85661_", "Z")
                                && p.hasField("com.mojang.blaze3d.vertex.BufferBuilder", "f_166762_", "Z")
                                && p.hasMethod("com.mojang.blaze3d.vertex.BufferBuilder", "m_85722_", "(I)V"))
                .mixin("TerrainSpriteMarkMixin", clientProp, p ->
                        p.hasClass("net.minecraft.client.renderer.texture.TextureAtlasSprite"))
                .mixin("TextureAtlasEpochMixin", clientProp, p ->
                        p.hasField("net.minecraft.client.renderer.texture.TextureAtlas", "f_118259_",
                                "Lnet/minecraft/resources/ResourceLocation;")
                                && p.hasField("net.minecraft.client.renderer.texture.TextureAtlas", "f_118265_",
                                "Lnet/minecraft/resources/ResourceLocation;")
                                && p.hasMethod("net.minecraft.client.renderer.texture.TextureAtlas", "m_118270_", "()V"))
                .mixin("ArmorTexturePathMixin", List.of(clientProp, "stannum.armorTexturePath"), p -> {
                    var layer = p.findClass("net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer");
                    return layer != null && RenderTarget.method(layer, "getArmorResource",
                            "(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/item/ItemStack;"
                                    + "Lnet/minecraft/world/entity/EquipmentSlot;Ljava/lang/String;)"
                                    + "Lnet/minecraft/resources/ResourceLocation;",
                            "837b0b90f76bc82a7b436dd8205e694cbfde96bf8bdfbdc17ca854b18a02f70d") != null;
                })
                .mixin("ItemRendererBewlrCacheMixin",
                        List.of(clientProp, "stannum.cacheCustomItemRenderers"), p ->
                        p.hasMethod("net.minecraft.client.renderer.entity.ItemRenderer", "m_6213_",
                                "(Lnet/minecraft/server/packs/resources/ResourceManager;)V")
                                && p.methodCallsOnce("net.minecraft.client.renderer.entity.ItemRenderer", "m_115143_",
                                "(Lnet/minecraft/world/item/ItemStack;"
                                        + "Lnet/minecraft/world/item/ItemDisplayContext;Z"
                                        + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                                        + "Lnet/minecraft/client/renderer/MultiBufferSource;II"
                                        + "Lnet/minecraft/client/resources/model/BakedModel;)V",
                                "net/minecraftforge/client/extensions/common/IClientItemExtensions",
                                "getCustomRenderer",
                                "()Lnet/minecraft/client/renderer/BlockEntityWithoutLevelRenderer;"))
                .mixin("ModelPoseResetAccessMixin", ModelPoseResetPatcher.PROPERTY, ModelPoseResetPatcher::matchesAccess)
                .mixin("ModelPartReusableStreamMixin",
                        List.of(clientProp, "stannum.fastModelPartReset"), p ->
                        p.hasField("net.minecraft.client.model.geom.ModelPart", "f_104213_", "Ljava/util/Map;")
                                && p.hasMethod("net.minecraft.client.model.geom.ModelPart", "m_171331_",
                                "()Ljava/util/stream/Stream;"))
                .mixin("ParticleEngineGoetyBatchMixin",
                        List.of(clientProp, "stannum.module.goety", "stannum.goetyParticleBatch"), p ->
                        p.hasClass("com.Polarice3.Goety.Goety")
                                && p.methodCalls("net.minecraft.client.particle.ParticleEngine", "render",
                                "(Lcom/mojang/blaze3d/vertex/PoseStack;"
                                        + "Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;"
                                        + "Lnet/minecraft/client/renderer/LightTexture;"
                                        + "Lnet/minecraft/client/Camera;F"
                                        + "Lnet/minecraft/client/renderer/culling/Frustum;)V",
                                "com/mojang/blaze3d/vertex/PoseStack", "m_85849_", "()V"))
                .mixin("FogColorSampleMixin", List.of(clientProp, FogColorSamplePatcher.PROPERTY), p ->
                        p.hasMethod(FogColorSamplePatcher.TARGET_CLASS_NAME, "m_109018_",
                                "(Lnet/minecraft/client/Camera;FLnet/minecraft/client/multiplayer/ClientLevel;IF)V")
                                && p.hasMethod(FogColorSamplePatcher.TARGET_CLASS_NAME, "m_109029_",
                                "(Lnet/minecraft/client/multiplayer/ClientLevel;"
                                        + "Lnet/minecraft/world/level/biome/BiomeManager;FIII)"
                                        + "Lnet/minecraft/world/phys/Vec3;"))
                .mixin("SubtleEffectsFrustumAccess", SubtleEffectsPatcher.PROPERTY,
                        SubtleEffectsPatcher::matchesFrustumAccess)
                .mixin("SingleQuadParticleZeroCiMixin", SubtleEffectsPatcher.PROPERTY,
                        SubtleEffectsPatcher::matchesSingleQuadParticle)
                .mixin("PoseStackPoolMixin", PoseStackPoolPatcher.PROPERTY,
                        PoseStackPoolPatcher::matches)
                .group(List.of("HierarchicalModelCacheMixin", "ModelPartDescendantCacheMixin"),
                        HierarchicalModelCachePatcher.PROPERTY, HierarchicalModelCachePatcher::matches)
                .mixin("ParticleEngineZeroLocalRefMixin", ParticleEngineLocalRefPatcher.PROPERTY,
                        ParticleEngineLocalRefPatcher::matches)
                .mixin("VisGraphZeroAllocMixin", ChunkMeshingCirPatcher.PROPERTY,
                        ChunkMeshingCirPatcher::matchesVisGraph)
                .mixin("EntityRendererZeroAllocCullMixin", EntityRendererCullPatcher.PROPERTY,
                        EntityRendererCullPatcher::matches)
                .mixin("LivingEntityRendererZeroCiMixin", LivingEntityRendererZeroCiPatcher.PROPERTY,
                        LivingEntityRendererZeroCiPatcher::matches)
                .build();
    }

    static MixinModule forge() {
        return MixinModule.forMod("forge", "forge", "Minecraft Forge", "forge")
                .aliasProperty("stannum.module.forge_capabilities")
                .anchors("net.minecraftforge.common.capabilities.CapabilityDispatcher")
                .mixin("ForgeLiteralTranslationsMixin", List.of("stannum.forgeLiteralTranslations",
                        "stannum.module.enhanced_boss_bars", "stannum.mod.enhanced_boss_bars"), p ->
                        p.findMod("enhanced_boss_bars") != null
                                && BytecodeMatch.original(BytecodeMatch.method(
                                p.findClass("com.nakuring.enhanced_boss_bars.CustomBarRenderer"), "onCustomGuiOverlay",
                                "(Lnet/minecraftforge/client/event/CustomizeGuiOverlayEvent$BossEventProgress;)V"),
                                "f918ce0ce0f225a1e8d2a6a6")
                                && BytecodeMatch.original(BytecodeMatch.method(
                                p.findClass("net.minecraftforge.internal.TextComponentMessageFormatHandler"), "handle",
                                "(Lnet/minecraft/network/chat/contents/TranslatableContents;Ljava/util/function/Consumer;"
                                        + "[Ljava/lang/Object;Ljava/lang/String;)I"), "3ab0f6ab18d1e2f072fe2447")
                                && BytecodeMatch.original(BytecodeMatch.method(p.findClass("net.minecraftforge.common.ForgeI18n"),
                                "parseFormat", "(Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/String;"),
                                "a99e1a6e959eee8aba499018")
                                && BytecodeMatch.original(BytecodeMatch.method(
                                p.findClass("net.minecraft.network.chat.contents.TranslatableContents"),
                                "m_237508_", "()Ljava/lang/String;"), "3d562a721e3a2923814b1987"))
                .mixin("RegistryDenseAppendMixin", "stannum.forgeRegistryDenseAppend", p ->
                        p.methodCallsOnce("net.minecraftforge.registries.NamespacedWrapper", "onAdded",
                                "(Lnet/minecraftforge/registries/RegistryManager;ILnet/minecraft/resources/ResourceKey;"
                                        + "Ljava/lang/Object;Ljava/lang/Object;)Lnet/minecraft/core/Holder$Reference;",
                                Opcodes.INVOKEINTERFACE, "it.unimi.dsi.fastutil.objects.ObjectList", "size", "(I)V"))
                .mixin("CapabilityListenersMixin", p ->
                        p.hasField("net.minecraftforge.common.util.LazyOptional", "listeners", "Ljava/util/Set;")
                                && p.hasMethod("net.minecraftforge.common.util.LazyOptional", "addListener", null)
                                && p.hasMethod("net.minecraftforge.common.util.LazyOptional", "removeListener", null)
                                && p.hasMethod("net.minecraftforge.common.util.LazyOptional", "invalidate", "()V"))
                .mixin("CapabilityDispatcherMixin", "stannum.universalCapabilityCache", p -> {
                    if (NoiseChunkWrapHelper.isModernFixFasterCapabilitiesEnabled(p)) {
                        return false;
                    }
                    String provider = "net.minecraftforge.common.capabilities.ICapabilityProvider";
                    String capability = "Lnet/minecraftforge/common/capabilities/Capability;";
                    String optional = "Lnet/minecraftforge/common/util/LazyOptional;";
                    String query = "(" + capability + "Lnet/minecraft/core/Direction;)" + optional;
                    return p.methodHasAccess("net.minecraftforge.common.capabilities.Capability", "orEmpty",
                            "(" + capability + optional + ")" + optional, Opcodes.ACC_PUBLIC, Opcodes.ACC_STATIC)
                            && p.methodCallsOnce("net.minecraftforge.common.capabilities.CapabilityDispatcher",
                            "getCapability", query, Opcodes.INVOKEINTERFACE, provider, "getCapability", query);
                })
                .mixin("BlockEntityRenderBbMixin", BlockEntityRenderBbCompat.PROPERTY, BlockEntityRenderBbPatcher::matches)
                .build();
    }

    static MixinModule modernfix() {
        String cacheEngine = "org.embeddedt.modernfix.resources.PackResourcesCacheEngine";
        String surfaceCtx = "net.minecraft.world.level.levelgen.SurfaceRules$Context";
        String biomeGetter = "org.embeddedt.modernfix.world.gen.PositionalBiomeGetter";

        return MixinModule.forMod("modernfix", "modernfix", "ModernFix", "modernfix")
                .anchors(cacheEngine, biomeGetter)
                .serverGroup(List.of("FluidCacheEmptyMixin"), ModernFixFluidCachePatcher.PROPERTY,
                        ModernFixFluidCachePatcher::matches)
                .mixin("ResourceListingMixin", p ->
                        p.hasClass("org.embeddedt.modernfix.resources.CachedResourcePath")
                                && p.hasClass("org.embeddedt.modernfix.util.PackTypeHelper")
                                && p.hasField(cacheEngine, "resourceListings", "Ljava/util/EnumMap;")
                                && p.hasMethod(cacheEngine, "awaitLoad", "()V")
                                && p.hasMethod(cacheEngine, "getResources",
                                "(Lnet/minecraft/server/packs/PackType;Ljava/lang/String;Ljava/lang/String;I"
                                        + "Ljava/util/function/Predicate;)Ljava/util/Collection;"))
                .mixin("SurfaceRuleBiomeSupplierMixin", p ->
                        p.hasClass(biomeGetter)
                                && publicInstance(p, biomeGetter, "<init>",
                                "(Ljava/util/function/Function;Lnet/minecraft/core/BlockPos$MutableBlockPos;)V")
                                && publicInstance(p, biomeGetter, "update", "(III)V")
                                && publicInstance(p, biomeGetter, "get", "()Lnet/minecraft/core/Holder;")
                                && p.hasField(surfaceCtx, "f_189542_", "Ljava/util/function/Function;")
                                && p.hasField(surfaceCtx, "f_189554_", "Lnet/minecraft/core/BlockPos$MutableBlockPos;")
                                && p.hasMethod(surfaceCtx, "m_189576_", "(IIIIII)V"))
                .build();
    }

    private static boolean publicInstance(BytecodeProbe probe, String owner, String name, String desc) {
        return probe.methodHasAccess(owner, name, desc, Opcodes.ACC_PUBLIC, Opcodes.ACC_STATIC | Opcodes.ACC_ABSTRACT);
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
