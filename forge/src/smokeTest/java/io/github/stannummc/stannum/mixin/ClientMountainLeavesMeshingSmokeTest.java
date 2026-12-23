package io.github.stannummc.stannum.mixin;

import io.github.stannummc.stannum.TestPaths;
import com.teamtea.eclipticseasons.common.core.map.MapChecker;
import io.github.stannummc.stannum.compat.UniformBiomeSliceAccess;
import io.github.stannummc.stannum.compat.eclipticseasons.EclipticSeasonsCompat;
import io.github.stannummc.stannum.config.PerformanceSettings;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import io.github.stannummc.stannum.mixin.embeddium.WorldSliceLookup;
import it.unimi.dsi.fastutil.ints.Int2ReferenceMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import me.jellysquid.mods.sodium.client.render.chunk.ChunkUpdateType;
import me.jellysquid.mods.sodium.client.render.chunk.RenderSection;
import me.jellysquid.mods.sodium.client.render.chunk.compile.executor.ChunkJobCollector;
import me.jellysquid.mods.sodium.client.render.chunk.lists.ChunkRenderList;
import me.jellysquid.mods.sodium.client.render.chunk.lists.SortedRenderLists;
import me.jellysquid.mods.sodium.client.world.biome.BiomeSlice;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSpecialEffects;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.GrassBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateHolder;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.awt.Color;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

public final class ClientMountainLeavesMeshingSmokeTest {
    private static final UnsafeBridge UNSAFE = UnsafeBridge.resolve();
    private static final long MIB = 1024L * 1024L;

    public static void main(String[] args) throws Exception {
        widenForgeAtClass("net.minecraft.util.ExtraCodecs", "net.minecraft.util.ExtraCodecs$EitherCodec");
        net.minecraft.SharedConstants.m_142977_();
        new net.minecraft.resources.ResourceLocation("stannum_test", "init");
        field(net.minecraft.server.Bootstrap.class, "f_135867_").setBoolean(null, true);
        Class.forName("net.minecraft.core.registries.BuiltInRegistries");
        testCullLessLeavesWorldSliceLookupDispatch();
        testTerrainSpriteZeroSpriteEnclosedSpaceAndFallback();
        testEclipticSeasonsFastPathsAndHsbEquivalence();
        testEclipticSeasonsMissingDependencyIsolation();
        testMountainInitialBuildSchedulingAndClonedCacheLimit();
        testUniformBiomeSliceAndColorCacheFastPath();
        testClonedSectionBlockEntitiesFastPath();
        testChlorideFastBlocksAndEmbeddiumPlusCompat();
        testBytecodeProbeContractsAgainstRealJars();
        testSliceCRealModJarsIfPresent();
        System.out.println("PASS: CullLessLeaves WorldSliceLocal dispatch, 0-sprite enclosed caching, "
                + "EclipticSeasons 0.10/0.15 fast paths, Chloride FastBlocks, mountain scheduling, uniform biome slice & BE cloning.");
    }

    private static void testBytecodeProbeContractsAgainstRealJars() {
        BytecodeProbe probe = BytecodeProbe.fromClassLoader(ClientMountainLeavesMeshingSmokeTest.class.getClassLoader());

        // Embeddium new & updated unit contracts
        String clonedSection = "me.jellysquid.mods.sodium.client.world.cloned.ClonedChunkSection";
        String biomeSlice = "me.jellysquid.mods.sodium.client.world.biome.BiomeSlice";
        String biomeColorCache = "me.jellysquid.mods.sodium.client.world.biome.BiomeColorCache";
        String chunkRenderList = "me.jellysquid.mods.sodium.client.render.chunk.lists.ChunkRenderList";

        check(probe.hasMethod(chunkRenderList, "getSectionsWithSpritesCount", "()I"),
                "ChunkRenderList.getSectionsWithSpritesCount()I missing on Embeddium");
        check(probe.hasMethod(clonedSection, "copyBlockEntities",
                "(Lnet/minecraft/world/level/chunk/LevelChunk;Lnet/minecraft/core/SectionPos;)"
                        + "Lit/unimi/dsi/fastutil/ints/Int2ReferenceMap;")
                && probe.hasMethod("me.jellysquid.mods.sodium.client.world.WorldSlice",
                "getLocalBlockIndex", "(III)I"),
                "ClonedSectionBlockEntitiesMixin contract mismatch on Embeddium");
        check(probe.hasField(biomeSlice, "biomes", "[Lnet/minecraft/core/Holder;")
                && probe.methodCallsOnce(biomeSlice, "update",
                "(Lnet/minecraft/client/multiplayer/ClientLevel;"
                        + "Lme/jellysquid/mods/sodium/client/world/cloned/ChunkRenderContext;)V",
                biomeSlice, "copyBiomeData",
                "(Lnet/minecraft/world/level/Level;"
                        + "Lme/jellysquid/mods/sodium/client/world/cloned/ChunkRenderContext;)V")
                && probe.hasMethod(biomeSlice, "getBiome", "(III)Lnet/minecraft/core/Holder;")
                && probe.hasField(biomeColorCache, "biomeData",
                "Lme/jellysquid/mods/sodium/client/world/biome/BiomeSlice;")
                && probe.hasField(biomeColorCache, "populateStamp", "J")
                && probe.hasField(biomeColorCache, "minX", "I")
                && probe.hasField(biomeColorCache, "minZ", "I")
                && probe.hasMethod(biomeColorCache, "getColor",
                "(Lnet/minecraft/world/level/ColorResolver;III)I"),
                "BiomeSliceUniformMixin + BiomeColorCacheUniformMixin contract mismatch on Embeddium");

        // EclipticSeasons contracts (verified when EclipticSeasons 0.10.x or 0.15.x JAR is on classpath)
        if (probe.findMod("eclipticseasons") != null) {
            String mapChecker = "com.teamtea.eclipticseasons.common.core.map.MapChecker";
            String modelManager = "com.teamtea.eclipticseasons.client.core.ModelManager";
            String extraModelManager = "com.teamtea.eclipticseasons.client.core.ExtraModelManager";
            String snowyWrapper = "com.teamtea.eclipticseasons.client.model.SnowyBakedModelWrapper";
            String colorsHandler = "com.teamtea.eclipticseasons.client.color.season.BiomeColorsHandler";
            String commonSeason = "com.teamtea.eclipticseasons.config.CommonConfig$Season";
            String commonSnow = "com.teamtea.eclipticseasons.config.CommonConfig$Snow";
            String clientRenderer = "com.teamtea.eclipticseasons.config.ClientConfig$Renderer";

            if (probe.hasClass(modelManager)) {
                check(probe.hasField(mapChecker, "blockTypeCache", "Ljava/util/Map;")
                        && probe.hasMethod(mapChecker, "<clinit>", "()V"),
                        "EclipticSeasonsMapCheckerMixin contract mismatch");
                check(probe.hasClass(snowyWrapper)
                        && probe.hasField(commonSeason, "snowyWinter",
                        "Lnet/minecraftforge/common/ForgeConfigSpec$BooleanValue;")
                        && probe.hasField(clientRenderer, "flowerOnGrass",
                        "Lnet/minecraftforge/common/ForgeConfigSpec$BooleanValue;")
                        && probe.hasMethod("com.teamtea.eclipticseasons.api.util.EclipticUtil",
                        "getNowSolarTerm",
                        "(Lnet/minecraft/world/level/Level;)Lcom/teamtea/eclipticseasons/api/constant/solar/SolarTerm;")
                        && probe.hasMethod(modelManager, "shouldCutoutMipped",
                        "(Lnet/minecraft/world/level/block/state/BlockState;)Z")
                        && probe.hasMethod(modelManager, "cancelTop",
                        "(Lnet/minecraft/client/resources/model/BakedModel;"
                                + "Lnet/minecraft/world/level/BlockAndTintGetter;"
                                + "Lnet/minecraft/world/level/block/state/BlockState;"
                                + "Lnet/minecraft/core/BlockPos;"
                                + "Lnet/minecraft/core/Direction;"
                                + "Lnet/minecraft/util/RandomSource;J"
                                + "Ljava/util/List;)Ljava/util/List;")
                        && probe.hasMethod(modelManager, "findModel",
                        "(Lnet/minecraft/world/level/BlockAndTintGetter;"
                                + "Lnet/minecraft/core/BlockPos;"
                                + "Lnet/minecraft/world/level/block/state/BlockState;"
                                + "Lnet/minecraft/util/RandomSource;)Lnet/minecraft/client/resources/model/BakedModel;"),
                        "EclipticSeasonsModelMixin contract mismatch");
            } else {
                check(probe.hasClass(extraModelManager)
                        && (probe.hasField(commonSnow, "snowyWinter",
                        "Lnet/minecraftforge/common/ForgeConfigSpec$BooleanValue;")
                        || probe.hasMethod("com.teamtea.eclipticseasons.config.CommonConfig", "isSnowyWinter", "()Z"))
                        && probe.hasField(extraModelManager, "snowyModelsCache", "Ljava/util/Map;")
                        && probe.hasField(extraModelManager, "snowyModelsCache2", "Ljava/util/Map;")
                        && probe.hasMethod(extraModelManager, "<clinit>", "()V")
                        && probe.hasMethod(extraModelManager, "shouldRenderedWithSnowInside",
                        "(Lnet/minecraft/world/level/BlockAndTintGetter;"
                                + "Lnet/minecraft/core/BlockPos;"
                                + "Lnet/minecraft/world/level/block/state/BlockState;"
                                + "Lnet/minecraft/core/BlockPos$MutableBlockPos;)"
                                + "Lnet/minecraft/client/resources/model/BakedModel;")
                        && probe.hasMethod(extraModelManager, "shouldBlockAsSnowyState",
                        "(Lnet/minecraft/world/level/block/state/BlockState;"
                                + "Lnet/minecraft/world/level/BlockAndTintGetter;"
                                + "Lnet/minecraft/core/BlockPos$MutableBlockPos;)"
                                + "Lnet/minecraft/world/level/block/state/BlockState;")
                        && probe.hasMethod(colorsHandler, "fixColor",
                        "([Lcom/teamtea/eclipticseasons/api/constant/solar/color/leaves/LeaveColor;"
                                + "Lnet/minecraft/core/BlockPos;"
                                + "Lcom/teamtea/eclipticseasons/api/constant/solar/SolarTerm;I)I"),
                        "EclipticSeasonsExtraModelMixin contract mismatch");
            }
            check(probe.hasField(clientRenderer, "seasonalGrassColorChange",
                    "Lnet/minecraftforge/common/ForgeConfigSpec$BooleanValue;")
                    && probe.hasField(colorsHandler, "GRASS_COLOR", "Lnet/minecraft/world/level/ColorResolver;")
                    && probe.hasField(colorsHandler, "FOLIAGE_COLOR", "Lnet/minecraft/world/level/ColorResolver;")
                    && probe.hasMethod(colorsHandler, "getSpruceColor",
                    "(Lnet/minecraft/world/level/block/state/BlockState;"
                            + "Lnet/minecraft/world/level/BlockAndTintGetter;"
                            + "Lnet/minecraft/core/BlockPos;I)I")
                    && probe.hasMethod(colorsHandler, "getBirchColor",
                    "(Lnet/minecraft/world/level/block/state/BlockState;"
                            + "Lnet/minecraft/world/level/BlockAndTintGetter;"
                            + "Lnet/minecraft/core/BlockPos;I)I")
                    && probe.hasMethod(colorsHandler, "getMangroveColor",
                    "(Lnet/minecraft/world/level/block/state/BlockState;"
                            + "Lnet/minecraft/world/level/BlockAndTintGetter;"
                            + "Lnet/minecraft/core/BlockPos;I)I")
                    && probe.hasMethod(colorsHandler, "getLeavesColor",
                    "(I[Lcom/teamtea/eclipticseasons/api/constant/solar/color/leaves/LeaveColor;"
                            + "Lnet/minecraft/core/BlockPos;)I")
                    && probe.hasMethod(colorsHandler, "lambda$static$0",
                    "(Lnet/minecraft/world/level/biome/Biome;DD)I")
                    && probe.hasMethod(colorsHandler, "lambda$static$1",
                    "(Lnet/minecraft/world/level/biome/Biome;DD)I"),
                    "EclipticSeasonsColorMixin contract mismatch");
            verifyMixinCleanLinkage(probe,
                    "io.github.stannummc.stannum.mixin.eclipticseasons.EclipticSeasonsColorMixin",
                    colorsHandler,
                    "com.teamtea.eclipticseasons.");
        }
    }

    private static void testCullLessLeavesWorldSliceLookupDispatch() throws Exception {
        Class<?> mixinClass = Class.forName("io.github.stannummc.stannum.mixin.culllessleaves.CullLessLeavesSliceMixin");
        Method sample = mixinClass.getDeclaredMethod("stannum$sampleLeafLine",
                BlockGetter.class, BlockPos.class, Direction.class, CallbackInfoReturnable.class);
        sample.setAccessible(true);

        BlockState leafState = fakeBlockState((Block) UNSAFE.allocateInstance(LeavesBlock.class), false);
        BlockState stoneState = fakeBlockState((Block) UNSAFE.allocateInstance(Block.class), false);

        AtomicInteger sliceLookups = new AtomicInteger();
        AtomicInteger slowPosLookups = new AtomicInteger();
        Map<BlockPos, BlockState> blocks = new HashMap<>();
        blocks.put(new BlockPos(10, 64, 19), leafState);
        blocks.put(new BlockPos(10, 64, 18), leafState);

        // Non-WorldSlice proxy implementing BlockGetter + WorldSliceLookup, matching Embeddium's WorldSliceLocal.
        BlockGetter worldSliceLocalProxy = (BlockGetter) Proxy.newProxyInstance(
                ClientMountainLeavesMeshingSmokeTest.class.getClassLoader(),
                new Class<?>[]{BlockGetter.class, WorldSliceLookup.class},
                (proxy, method, methodArgs) -> {
                    if ("stannum$getBlockState".equals(method.getName())) {
                        sliceLookups.incrementAndGet();
                        int x = (Integer) methodArgs[0];
                        int y = (Integer) methodArgs[1];
                        int z = (Integer) methodArgs[2];
                        return blocks.get(new BlockPos(x, y, z));
                    }
                    if ("m_8055_".equals(method.getName())) {
                        slowPosLookups.incrementAndGet();
                    }
                    return null;
                });

        field(mixinClass, "stannum$cachedDepth").setInt(null, 2);
        field(mixinClass, "stannum$depthTimestampNs").setLong(null, System.nanoTime());
        field(mixinClass, "stannum$depthInitialized").setBoolean(null, true);

        var cullHit = new CallbackInfoReturnable<Boolean>("shouldCullSide", true);
        sample.invoke(null, worldSliceLocalProxy, new BlockPos(10, 64, 20), Direction.NORTH, cullHit);
        check(cullHit.isCancelled() && Boolean.TRUE.equals(cullHit.getReturnValue()),
                "WorldSliceLocal proxy with 2 leaves along NORTH must cull");
        check(sliceLookups.get() == 2 && slowPosLookups.get() == 0,
                "CullLessLeaves fast path must use (x,y,z) WorldSliceLookup with 0 BlockPos lookups");

        blocks.put(new BlockPos(10, 64, 18), stoneState);
        var cullMiss = new CallbackInfoReturnable<Boolean>("shouldCullSide", true);
        sample.invoke(null, worldSliceLocalProxy, new BlockPos(10, 64, 20), Direction.NORTH, cullMiss);
        check(cullMiss.isCancelled() && Boolean.FALSE.equals(cullMiss.getReturnValue()),
                "Non-leaf block within depth must stop culling");

        BlockGetter plainWorld = new PlainBlockGetter();
        var fallback = new CallbackInfoReturnable<Boolean>("shouldCullSide", true);
        sample.invoke(null, plainWorld, new BlockPos(10, 64, 20), Direction.NORTH, fallback);
        check(!fallback.isCancelled(), "Non-WorldSliceLookup BlockGetter must fall back to upstream");

        // Expired depth cache in uninitialized/headless FML environment must fall back cleanly without crashing
        field(mixinClass, "stannum$depthTimestampNs").setLong(null, System.nanoTime() - 1_000_000_000L);
        var uninitFallback = new CallbackInfoReturnable<Boolean>("shouldCullSide", true);
        sample.invoke(null, worldSliceLocalProxy, new BlockPos(10, 64, 20), Direction.NORTH, uninitFallback);
        check(!uninitFallback.isCancelled(), "Uninitialized CullLessLeaves depth refresh must fall back to upstream");
    }

    private static void testTerrainSpriteZeroSpriteEnclosedSpaceAndFallback() throws Exception {
        Class<?> mixinClass = Class.forName("io.github.stannummc.stannum.mixin.embeddium.TerrainSpriteSchedulingMixin");
        Object instance = allocateSubclassInstance(mixinClass);

        ChunkRenderList zeroSpriteRegion = (ChunkRenderList) UNSAFE.allocateInstance(ChunkRenderList.class);
        field(ChunkRenderList.class, "sectionsWithSpritesCount").setInt(zeroSpriteRegion, 0);
        Constructor<SortedRenderLists> listsCtor = SortedRenderLists.class.getDeclaredConstructor(ObjectArrayList.class);
        listsCtor.setAccessible(true);
        SortedRenderLists enclosedCaveLists = listsCtor.newInstance(ObjectArrayList.of(zeroSpriteRegion));

        field(mixinClass, "renderLists").set(instance, enclosedCaveLists);
        field(mixinClass, "stannum$visibleSprites").set(instance, new ArrayList<TextureAtlasSprite>());
        field(mixinClass, "stannum$terrainPass").setLong(instance, 1L);
        field(mixinClass, "stannum$scanEpoch").setLong(instance, 12L);
        field(mixinClass, "stannum$passStarted").setBoolean(instance, true);

        Method finish = mixinClass.getDeclaredMethod("stannum$finishTerrainSpritePass", CallbackInfo.class);
        Method invalidate = mixinClass.getDeclaredMethod("stannum$invalidateTerrainSprites", CallbackInfo.class);
        finish.setAccessible(true);
        invalidate.setAccessible(true);

        var cb = new CallbackInfo("tickVisibleRenders", true);
        finish.invoke(instance, cb);
        check(field(mixinClass, "stannum$spriteLists").get(instance) == enclosedCaveLists
                        && field(mixinClass, "stannum$fullScanEpoch").getLong(instance) == 12L
                        && field(mixinClass, "stannum$lastMarkedEpoch").getLong(instance) == 12L,
                "Enclosed 0-sprite renderLists must cache for the 20 Hz atlas epoch");

        invalidate.invoke(instance, new CallbackInfo("resetRenderLists", false));
        check(field(mixinClass, "stannum$spriteLists").get(instance) == null,
                "resetRenderLists must invalidate cached spriteLists");

        // Competing third-party Mixin overrides markSpriteActive when sprites WERE expected: must NOT cache!
        field(mixinClass, "stannum$fullScanEpoch").setLong(instance, 0L);
        field(mixinClass, "stannum$terrainPass").setLong(instance, 2L);
        field(mixinClass, "stannum$scanEpoch").setLong(instance, 13L);
        field(mixinClass, "stannum$passStarted").setBoolean(instance, true);
        field(mixinClass, "stannum$redirectObserved").setBoolean(instance, true);
        field(mixinClass, "stannum$expectedSpriteMark").setBoolean(instance, true);
        field(mixinClass, "stannum$markObserved").setBoolean(instance, false);
        finish.invoke(instance, cb);
        check(field(mixinClass, "stannum$spriteLists").get(instance) == null
                        && field(mixinClass, "stannum$fullScanEpoch").getLong(instance) == 0L,
                "Competing markSpriteActive redirect on non-empty sprites must preserve native per-frame loop");
    }

    private static void testEclipticSeasonsFastPathsAndHsbEquivalence() throws Exception {
        // 1. Verify HSB-to-RGB bit-for-bit equivalence against java.awt.Color.HSBtoRGB across 10,000+ samples
        float[] saturations = {0.0F, 0.25F, 0.73F, 1.0F};
        float[] brightnesses = {0.0F, 0.37F, 0.85F, 1.0F};
        for (int i = -120; i <= 720; i++) {
            float hue = i / 600.0F;
            for (float s : saturations) {
                for (float b : brightnesses) {
                    int expected = Color.HSBtoRGB(hue, s, b);
                    int actual = EclipticSeasonsCompat.hsbToRgb(hue, s, b);
                    check(expected == actual,
                            "HSB mismatch at h=" + hue + " s=" + s + " b=" + b
                                    + ": expected=" + Integer.toHexString(expected)
                                    + " actual=" + Integer.toHexString(actual));
                }
            }
        }

        // 2. Verify MapChecker blockTypeCache ConcurrentHashMap upgrade & logout clear (0.10.x; removed in 0.15.x)
        BlockState stone = fakeBlockState((Block) UNSAFE.allocateInstance(Block.class), false);
        Field blockTypeCacheField = null;
        try {
            blockTypeCacheField = MapChecker.class.getDeclaredField("blockTypeCache");
        } catch (NoSuchFieldException ignoredOn015) {
        }
        if (blockTypeCacheField != null) {
            @SuppressWarnings("unchecked")
            Map<BlockState, Integer> initialMap = (Map<BlockState, Integer>) blockTypeCacheField.get(null);
            initialMap.put(stone, 1);
            Class<?> mapMixin = Class.forName("io.github.stannummc.stannum.mixin.eclipticseasons.EclipticSeasonsMapCheckerMixin");
            Method initMap = mapMixin.getDeclaredMethod("stannum$useConcurrentBlockTypeCache", CallbackInfo.class);
            initMap.setAccessible(true);
            initMap.invoke(null, new CallbackInfo("<clinit>", false));
            @SuppressWarnings("unchecked")
            Map<BlockState, Integer> upgradedMap = (Map<BlockState, Integer>) blockTypeCacheField.get(null);
            check(upgradedMap instanceof ConcurrentHashMap,
                    "MapChecker.blockTypeCache must be upgraded to ConcurrentHashMap");
            check(Integer.valueOf(1).equals(upgradedMap.get(stone)),
                    "Existing blockTypeCache entries must be preserved");
            upgradedMap.clear();
            check(upgradedMap.isEmpty(), "blockTypeCache.clear() on logout must empty map");
        }

        // 3. Verify ModelManager fast-paths & fallbacks
        Class<?> modelMixin = Class.forName("io.github.stannummc.stannum.mixin.eclipticseasons.EclipticSeasonsModelMixin");
        Method fastCancelTop = modelMixin.getDeclaredMethod("stannum$fastCancelTop",
                BakedModel.class, BlockAndTintGetter.class, BlockState.class, BlockPos.class,
                Direction.class, RandomSource.class, long.class, List.class, CallbackInfoReturnable.class);
        Method fastFindModel = modelMixin.getDeclaredMethod("stannum$fastFindModel",
                BlockAndTintGetter.class, BlockPos.class, BlockState.class, RandomSource.class,
                CallbackInfoReturnable.class);
        Method fastCutout = modelMixin.getDeclaredMethod("stannum$fastCutoutMipped",
                BlockState.class, CallbackInfoReturnable.class);
        fastCancelTop.setAccessible(true);
        fastFindModel.setAccessible(true);
        fastCutout.setAccessible(true);

        Class<?> colorMixin = Class.forName("io.github.stannummc.stannum.mixin.eclipticseasons.EclipticSeasonsColorMixin");
        Method fastSpruceColor = colorMixin.getDeclaredMethod("stannum$fastSpruceColor",
                BlockState.class, BlockAndTintGetter.class, BlockPos.class, int.class, CallbackInfoReturnable.class);
        Method fastLeavesColor = colorMixin.getDeclaredMethod("stannum$fastLeavesColor",
                int.class, com.teamtea.eclipticseasons.api.constant.solar.color.leaves.LeaveColor[].class,
                BlockPos.class, CallbackInfoReturnable.class);
        Method fastFixBirchColor = colorMixin.getDeclaredMethod("stannum$fastFixBirchColor",
                com.teamtea.eclipticseasons.api.constant.solar.color.leaves.LeaveColor[].class,
                BlockPos.class,
                com.teamtea.eclipticseasons.api.constant.solar.SolarTerm.class,
                int.class,
                CallbackInfoReturnable.class);
        fastSpruceColor.setAccessible(true);
        fastLeavesColor.setAccessible(true);
        fastFixBirchColor.setAccessible(true);

        Class<?> extraModelMixin = Class.forName("io.github.stannummc.stannum.mixin.eclipticseasons.EclipticSeasonsExtraModelMixin");
        Method initSnowCaches = extraModelMixin.getDeclaredMethod("stannum$useConcurrentSnowyModelCaches", CallbackInfo.class);
        Method fastSkipSnowInside = extraModelMixin.getDeclaredMethod("stannum$fastSkipSnowInside",
                BlockAndTintGetter.class, BlockPos.class, BlockState.class, BlockPos.MutableBlockPos.class,
                CallbackInfoReturnable.class);
        Method fastSkipSnowyState = extraModelMixin.getDeclaredMethod("stannum$fastSkipSnowyState",
                BlockState.class, BlockAndTintGetter.class, BlockPos.MutableBlockPos.class,
                CallbackInfoReturnable.class);
        initSnowCaches.setAccessible(true);
        fastSkipSnowInside.setAccessible(true);
        fastSkipSnowyState.setAccessible(true);

        BlockState grass = fakeBlockState((Block) UNSAFE.allocateInstance(GrassBlock.class), false);
        List<BakedQuad> quads = Collections.emptyList();
        BakedModel dummyModel = (BakedModel) Proxy.newProxyInstance(
                ClientMountainLeavesMeshingSmokeTest.class.getClassLoader(),
                new Class<?>[]{BakedModel.class},
                (p, m, a) -> null);

        // Verify ExtraModelManager snowyModelsCache & snowyModelsCache2 ConcurrentHashMap upgrade
        field(extraModelMixin, "snowyModelsCache").set(null, new java.util.IdentityHashMap<>(Map.of(stone, dummyModel)));
        field(extraModelMixin, "snowyModelsCache2").set(null, new java.util.IdentityHashMap<>(Map.of(grass, dummyModel)));
        initSnowCaches.invoke(null, new CallbackInfo("<clinit>", false));
        Map<?, ?> snowCache1 = (Map<?, ?>) field(extraModelMixin, "snowyModelsCache").get(null);
        Map<?, ?> snowCache2 = (Map<?, ?>) field(extraModelMixin, "snowyModelsCache2").get(null);
        check(snowCache1 instanceof ConcurrentHashMap && snowCache1.get(stone) == dummyModel,
                "ExtraModelManager.snowyModelsCache must be ConcurrentHashMap preserving existing entries");
        check(snowCache2 instanceof ConcurrentHashMap && snowCache2.get(grass) == dummyModel,
                "ExtraModelManager.snowyModelsCache2 must be ConcurrentHashMap preserving existing entries");

        // Verify 0.15.x fixColor HSB equivalence for BirchLeavesColor[]
        BlockPos samplePos = new BlockPos(37, 94, -51);
        var birchColors = com.teamtea.eclipticseasons.api.constant.solar.color.leaves.BirchLeavesColor.collectValues();
        var autumnTerm = com.teamtea.eclipticseasons.api.constant.solar.SolarTerm.AUTUMNAL_EQUINOX;
        var springTerm = com.teamtea.eclipticseasons.api.constant.solar.SolarTerm.SPRING_EQUINOX;
        float sx = (float) ((Math.sin((float) samplePos.m_123341_() / 16.0F) + 1.0D) / 2.0D);
        float sy = (float) ((Math.sin((float) samplePos.m_123342_() / 128.0F) + 1.0D) / 2.0D);
        float sz = (float) ((Math.sin((float) samplePos.m_123343_() / 32.0F) + 1.0D) / 2.0D);
        int expectedAutumnRgb = Color.getHSBColor(0.025F + ((sx + sy + sz) / 3.0F) * 0.14F, 1.0F, 1.0F).getRGB();

        var fixAutumnCb = new CallbackInfoReturnable<Integer>("fixColor", true);
        fastFixBirchColor.invoke(null, birchColors, samplePos, autumnTerm, 0x80A755, fixAutumnCb);
        check(fixAutumnCb.isCancelled() && Integer.valueOf(expectedAutumnRgb).equals(fixAutumnCb.getReturnValue()),
                "fixColor in autumn must match java.awt.Color.getHSBColor bit-for-bit");

        var fixSpringCb = new CallbackInfoReturnable<Integer>("fixColor", true);
        fastFixBirchColor.invoke(null, birchColors, samplePos, springTerm, 0x80A755, fixSpringCb);
        check(fixSpringCb.isCancelled() && Integer.valueOf(0x80A755).equals(fixSpringCb.getReturnValue()),
                "fixColor in spring must preserve input target color");

        try {
            // Stock 1.6.8 config: SnowyWinter=false, FlowerOnGrass=true, SeasonalGrassColorChange=false
            EclipticSeasonsCompat.setTestOverride(false, true, false, false, null, null);

            var cutoutCb = new CallbackInfoReturnable<Boolean>("shouldCutoutMipped", true);
            fastCutout.invoke(null, stone, cutoutCb);
            check(cutoutCb.isCancelled() && Boolean.FALSE.equals(cutoutCb.getReturnValue()),
                    "shouldCutoutMipped must fast-return false when !SnowyWinter");

            var cancelTopCb = new CallbackInfoReturnable<List<BakedQuad>>("cancelTop", true);
            fastCancelTop.invoke(null, dummyModel, null, stone, BlockPos.f_121853_, Direction.UP, null, 0L, quads, cancelTopCb);
            check(cancelTopCb.isCancelled() && cancelTopCb.getReturnValue() == quads,
                    "cancelTop must immediately return quads when !SnowyWinter and not SnowyBakedModelWrapper");

            var stoneFindCb = new CallbackInfoReturnable<BakedModel>("findModel", true);
            fastFindModel.invoke(null, null, BlockPos.f_121853_, stone, null, stoneFindCb);
            check(stoneFindCb.isCancelled() && stoneFindCb.getReturnValue() == null,
                    "findModel must short-circuit non-GrassBlock to null when !SnowyWinter");

            var snowInsideOffCb = new CallbackInfoReturnable<BakedModel>("shouldRenderedWithSnowInside", true);
            fastSkipSnowInside.invoke(null, null, samplePos, stone, null, snowInsideOffCb);
            check(snowInsideOffCb.isCancelled() && snowInsideOffCb.getReturnValue() == null,
                    "shouldRenderedWithSnowInside must return null when !SnowyWinter");

            var snowyStateOffCb = new CallbackInfoReturnable<BlockState>("shouldBlockAsSnowyState", true);
            fastSkipSnowyState.invoke(null, grass, null, null, snowyStateOffCb);
            check(snowyStateOffCb.isCancelled() && snowyStateOffCb.getReturnValue() == grass,
                    "shouldBlockAsSnowyState must return input state when !SnowyWinter");

            var leavesColorCb = new CallbackInfoReturnable<Integer>("getLeavesColor", true);
            fastLeavesColor.invoke(null, 0x48B518, null, BlockPos.f_121853_, leavesColorCb);
            check(leavesColorCb.isCancelled() && Integer.valueOf(0x48B518).equals(leavesColorCb.getReturnValue()),
                    "getLeavesColor must fast-return original color when !SeasonalGrassColorChange");

            // 0.15.x: SeasonalGrassColorChange=true, SeasonalColorChangeExtend=false -> leaves short-circuit, grass enabled!
            EclipticSeasonsCompat.setTestOverride(false, true, true, false, true, false, null, null);
            check(EclipticSeasonsCompat.isSeasonalColorEnabled() && !EclipticSeasonsCompat.isLeavesSeasonalColorEnabled(),
                    "isLeavesSeasonalColorEnabled must be false when seasonalColorChangeExtend=false");
            var spruceNoExtendCb = new CallbackInfoReturnable<Integer>("getSpruceColor", true);
            fastSpruceColor.invoke(null, stone, null, samplePos, 0, spruceNoExtendCb);
            check(spruceNoExtendCb.isCancelled(), "getSpruceColor must short-circuit when !seasonalColorChangeExtend");
            var leavesNoExtendCb = new CallbackInfoReturnable<Integer>("getLeavesColor", true);
            fastLeavesColor.invoke(null, 0x48B518, birchColors, samplePos, leavesNoExtendCb);
            check(leavesNoExtendCb.isCancelled() && Integer.valueOf(0x48B518).equals(leavesNoExtendCb.getReturnValue()),
                    "getLeavesColor must short-circuit when !seasonalColorChangeExtend");

            // 0.10 / 0.15.x: SeasonalGrassColorChange=true, SeasonalColorChangeExtend=true -> let native body execute!
            EclipticSeasonsCompat.setTestOverride(false, true, true, true, true, false, null, null);
            check(EclipticSeasonsCompat.isLeavesSeasonalColorEnabled(),
                    "isLeavesSeasonalColorEnabled must be true when both flags are enabled");
            var leavesEnabledCb = new CallbackInfoReturnable<Integer>("getLeavesColor", true);
            fastLeavesColor.invoke(null, 0x48B518, birchColors, samplePos, leavesEnabledCb);
            check(!leavesEnabledCb.isCancelled(),
                    "getLeavesColor must delegate to upstream solar-term/smooth blending body when enabled");

            // SnowyWinter=false, FlowerOnGrass=false -> GrassBlock also short-circuits immediately
            EclipticSeasonsCompat.setTestOverride(false, false, false, true, null, null);
            var grassNoFlowerCb = new CallbackInfoReturnable<BakedModel>("findModel", true);
            fastFindModel.invoke(null, null, BlockPos.f_121853_, grass, null, grassNoFlowerCb);
            check(grassNoFlowerCb.isCancelled() && grassNoFlowerCb.getReturnValue() == null,
                    "GrassBlock must short-circuit when !SnowyWinter and !FlowerOnGrass");

            // SnowyWinter=true -> must NOT short-circuit findModel, cancelTop, shouldRenderedWithSnowInside, or shouldBlockAsSnowyState
            EclipticSeasonsCompat.setTestOverride(true, true, false, true, null, null);
            var snowyFindCb = new CallbackInfoReturnable<BakedModel>("findModel", true);
            fastFindModel.invoke(null, null, BlockPos.f_121853_, stone, null, snowyFindCb);
            check(!snowyFindCb.isCancelled(), "SnowyWinter=true must delegate findModel to upstream");

            var snowyTopCb = new CallbackInfoReturnable<List<BakedQuad>>("cancelTop", true);
            fastCancelTop.invoke(null, dummyModel, null, stone, BlockPos.f_121853_, Direction.UP, null, 0L, quads, snowyTopCb);
            check(!snowyTopCb.isCancelled(), "SnowyWinter=true must delegate cancelTop to upstream");

            var snowInsideOnCb = new CallbackInfoReturnable<BakedModel>("shouldRenderedWithSnowInside", true);
            fastSkipSnowInside.invoke(null, null, samplePos, stone, null, snowInsideOnCb);
            check(!snowInsideOnCb.isCancelled(), "SnowyWinter=true must delegate shouldRenderedWithSnowInside to upstream");

            var snowyStateOnCb = new CallbackInfoReturnable<BlockState>("shouldBlockAsSnowyState", true);
            fastSkipSnowyState.invoke(null, grass, null, null, snowyStateOnCb);
            check(!snowyStateOnCb.isCancelled(), "SnowyWinter=true must delegate shouldBlockAsSnowyState to upstream");
        } finally {
            EclipticSeasonsCompat.clearTestOverride();
        }
    }

    private static void testEclipticSeasonsMissingDependencyIsolation() throws Exception {
        ClassLoader parent = ClientMountainLeavesMeshingSmokeTest.class.getClassLoader();
        ClassLoader isolated = new ClassLoader(parent) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (name.startsWith("com.teamtea.eclipticseasons.")) {
                    throw new ClassNotFoundException(name);
                }
                if (name.startsWith("io.github.stannummc.stannum.compat.eclipticseasons.EclipticSeasonsCompat")) {
                    Class<?> loaded = findLoadedClass(name);
                    if (loaded == null) {
                        String res = name.replace('.', '/') + ".class";
                        try (var in = parent.getResourceAsStream(res)) {
                            if (in == null) {
                                throw new ClassNotFoundException(name);
                            }
                            byte[] bytes = in.readAllBytes();
                            loaded = defineClass(name, bytes, 0, bytes.length);
                        } catch (java.io.IOException ioe) {
                            throw new ClassNotFoundException(name, ioe);
                        }
                    }
                    if (resolve) {
                        resolveClass(loaded);
                    }
                    return loaded;
                }
                return super.loadClass(name, resolve);
            }
        };
        Class<?> isolatedCompat = Class.forName("io.github.stannummc.stannum.compat.eclipticseasons.EclipticSeasonsCompat", true, isolated);
        check(!(Boolean) isolatedCompat.getMethod("isPresent").invoke(null),
                "EclipticSeasonsCompat.isPresent() must be false when mod is absent");
        check(!(Boolean) isolatedCompat.getMethod("isReady").invoke(null),
                "EclipticSeasonsCompat.isReady() must be false when mod is absent");
        check(!(Boolean) isolatedCompat.getMethod("isSeasonalColorEnabled").invoke(null),
                "EclipticSeasonsCompat.isSeasonalColorEnabled() must be false when mod is absent");
        ColorResolver dummy = (b, x, z) -> 0;
        check(!(Boolean) isolatedCompat.getMethod("isPositionInvariantFoliageResolver", ColorResolver.class).invoke(null, dummy),
                "isPositionInvariantFoliageResolver must return false without loading EclipticSeasons classes");
        check(!(Boolean) isolatedCompat.getMethod("isPositionInvariantGrassResolver", ColorResolver.class).invoke(null, dummy),
                "isPositionInvariantGrassResolver must return false without loading EclipticSeasons classes");
    }

    private static void testMountainInitialBuildSchedulingAndClonedCacheLimit() throws Exception {
        var desktop = PerformanceSettings.resolve(4096L * MIB, 12, null);
        var lowMem = PerformanceSettings.resolve(3400L * MIB, 12, null);
        check(desktop.clonedSectionCacheLimit() == 1536,
                "Expected desktop clonedSectionCacheLimit=1536, got " + desktop.clonedSectionCacheLimit());
        check(lowMem.clonedSectionCacheLimit() == 512,
                "Expected low-memory clonedSectionCacheLimit=512, got " + lowMem.clonedSectionCacheLimit());

        Class<?> schedClass = Class.forName("io.github.stannummc.stannum.mixin.embeddium.ChunkRenderSchedulingMixin");
        Object sched = allocateSubclassInstance(schedClass);
        Map<ChunkUpdateType, ArrayDeque<RenderSection>> queues = new EnumMap<>(ChunkUpdateType.class);
        ArrayDeque<RenderSection> initialQueue = new ArrayDeque<>();
        ArrayDeque<RenderSection> rebuildQueue = new ArrayDeque<>();
        for (int i = 0; i < 40; i++) {
            initialQueue.add((RenderSection) UNSAFE.allocateInstance(RenderSection.class));
        }
        for (int i = 0; i < 30; i++) {
            rebuildQueue.add((RenderSection) UNSAFE.allocateInstance(RenderSection.class));
        }
        queues.put(ChunkUpdateType.INITIAL_BUILD, initialQueue);
        queues.put(ChunkUpdateType.REBUILD, rebuildQueue);
        field(schedClass, "rebuildLists").set(sched, queues);

        List<Object> submitted = new ArrayList<>();
        ChunkJobCollector collector = createFakeCollector(8, submitted);

        Method reserveMethod = schedClass.getDeclaredMethod("stannum$reserveInitialBuildSlots",
                ChunkJobCollector.class, ChunkJobCollector.class, ChunkUpdateType.class);
        reserveMethod.setAccessible(true);

        // Tall mountain burst (initialPending=40 >= 32, budget=8): reserves (8*3)/4 = 6 slots for INITIAL_BUILD,
        // so REBUILD can only take 8 - 6 = 2 slots.
        check((Boolean) reserveMethod.invoke(sched, collector, collector, ChunkUpdateType.REBUILD),
                "REBUILD slot 0 should be allowed when budget=8, reserve=6");
        submitted.add(new Object());
        submitted.add(new Object());
        check(!(Boolean) reserveMethod.invoke(sched, collector, collector, ChunkUpdateType.REBUILD),
                "REBUILD slot 2 must be held back so 6/8 slots remain for mountain INITIAL_BUILD");

        // Steady state (initialPending=4, rebuildPending=30): reserves 8/4 = 2 slots, allowing 6 REBUILD slots.
        while (initialQueue.size() > 4) {
            initialQueue.poll();
        }
        check((Boolean) reserveMethod.invoke(sched, collector, collector, ChunkUpdateType.REBUILD),
                "Steady-state REBUILD should regain 3/4 of budget when initialPending is small");
    }

    @SuppressWarnings("unchecked")
    private static void testUniformBiomeSliceAndColorCacheFastPath() throws Exception {
        Class<?> sliceMixinClass = Class.forName("io.github.stannummc.stannum.mixin.embeddium.BiomeSliceUniformMixin");
        Object sliceMixin = allocateSubclassInstance(sliceMixinClass);

        Biome plainBiome = fakeBiome(BiomeSpecialEffects.GrassColorModifier.NONE);
        Biome swampBiome = fakeBiome(BiomeSpecialEffects.GrassColorModifier.SWAMP);
        Holder<Biome> plainHolder = Holder.m_205709_(plainBiome);
        Holder<Biome> swampHolder = Holder.m_205709_(swampBiome);

        Holder<Biome>[] uniformArray = new Holder[1728];
        java.util.Arrays.fill(uniformArray, plainHolder);
        field(sliceMixinClass, "biomes").set(sliceMixin, uniformArray);

        Method detect = sliceMixinClass.getDeclaredMethod("stannum$detectUniformSlice",
                net.minecraft.client.multiplayer.ClientLevel.class,
                me.jellysquid.mods.sodium.client.world.cloned.ChunkRenderContext.class,
                CallbackInfo.class);
        Method getBiome = sliceMixinClass.getDeclaredMethod("stannum$fastUniformBiome",
                int.class, int.class, int.class, CallbackInfoReturnable.class);
        detect.setAccessible(true);
        getBiome.setAccessible(true);

        var updateCb = new CallbackInfo("update", true);
        detect.invoke(sliceMixin, null, null, updateCb);
        check(updateCb.isCancelled()
                        && ((UniformBiomeSliceAccess) sliceMixin).stannum$getUniformBiome() == plainHolder,
                "Uniform 1728-cell BiomeSlice must skip calculateBias/calculateUniform and expose uniform holder");

        var getBiomeCb = new CallbackInfoReturnable<Holder<Biome>>("getBiome", true);
        getBiome.invoke(sliceMixin, 100, 120, -40, getBiomeCb);
        check(getBiomeCb.isCancelled() && getBiomeCb.getReturnValue() == plainHolder,
                "BiomeSlice.getBiome must return uniform holder at HEAD");

        // Mixed biome border must NOT cancel update
        field(sliceMixinClass, "stannum$uniformBiome").set(sliceMixin, null);
        uniformArray[1727] = swampHolder;
        var mixedCb = new CallbackInfo("update", true);
        detect.invoke(sliceMixin, null, null, mixedCb);
        check(!mixedCb.isCancelled()
                        && ((UniformBiomeSliceAccess) sliceMixin).stannum$getUniformBiome() == null,
                "Non-uniform BiomeSlice must run upstream Voronoi bias/uniform calculation");

        // Test BiomeColorCacheUniformMixin O(1) stamp cache & GrassColorModifier.SWAMP fallback
        Class<?> colorCacheMixinClass = Class.forName("io.github.stannummc.stannum.mixin.embeddium.BiomeColorCacheUniformMixin");
        Object colorCacheMixin = allocateSubclassInstance(colorCacheMixinClass);
        AtomicInteger resolverCalls = new AtomicInteger();
        ColorResolver originalFoliage = BiomeColors.f_108790_;
        ColorResolver originalGrass = BiomeColors.f_108789_;
        ColorResolver countingFoliage = (b, x, z) -> {
            resolverCalls.incrementAndGet();
            return 0x59AE30;
        };
        ColorResolver countingGrass = (b, x, z) -> {
            resolverCalls.incrementAndGet();
            return 0x79C05A;
        };

        Holder<Biome>[] holderRef = new Holder[]{plainHolder};
        BiomeSlice fakeBiomeSlice = createFakeUniformBiomeSlice(holderRef);
        field(colorCacheMixinClass, "biomeData").set(colorCacheMixin, fakeBiomeSlice);
        field(colorCacheMixinClass, "populateStamp").setLong(colorCacheMixin, 5L);
        field(colorCacheMixinClass, "minX").setInt(colorCacheMixin, 16);
        field(colorCacheMixinClass, "minZ").setInt(colorCacheMixin, 32);

        Method fastColor = colorCacheMixinClass.getDeclaredMethod("stannum$fastUniformColor",
                ColorResolver.class, int.class, int.class, int.class, CallbackInfoReturnable.class);
        fastColor.setAccessible(true);

        setStaticField(BiomeColors.class, "f_108790_", countingFoliage);
        setStaticField(BiomeColors.class, "f_108789_", countingGrass);
        try {
            EclipticSeasonsCompat.setTestOverride(false, true, false, false, countingGrass, countingFoliage);

            for (int i = 0; i < 64; i++) {
                var c = new CallbackInfoReturnable<Integer>("getColor", true);
                fastColor.invoke(colorCacheMixin, countingFoliage, 16 + (i & 15), 80, 32 + (i >> 2), c);
                check(c.isCancelled() && Integer.valueOf(0x59AE30).equals(c.getReturnValue()),
                        "Uniform foliage color must fast-return 0x59AE30");
            }
            check(resolverCalls.get() == 1,
                    "Uniform foliage resolver must be evaluated once per populateStamp, got " + resolverCalls.get());

            var grassNone = new CallbackInfoReturnable<Integer>("getColor", true);
            fastColor.invoke(colorCacheMixin, countingGrass, 20, 80, 36, grassNone);
            check(grassNone.isCancelled() && Integer.valueOf(0x79C05A).equals(grassNone.getReturnValue())
                            && resolverCalls.get() == 2,
                    "Uniform grass with GrassColorModifier.NONE must fast-return");

            // Swamp modifier depends on Perlin (x,z) noise: must NOT take uniform shortcut!
            holderRef[0] = swampHolder;
            field(colorCacheMixinClass, "populateStamp").setLong(colorCacheMixin, 6L);
            var grassSwamp = new CallbackInfoReturnable<Integer>("getColor", true);
            fastColor.invoke(colorCacheMixin, countingGrass, 20, 80, 36, grassSwamp);
            check(!grassSwamp.isCancelled(),
                    "Swamp GrassColorModifier must fall back to per-(x,z) sampling");
        } finally {
            setStaticField(BiomeColors.class, "f_108790_", originalFoliage);
            setStaticField(BiomeColors.class, "f_108789_", originalGrass);
            EclipticSeasonsCompat.clearTestOverride();
        }
    }

    @SuppressWarnings("unchecked")
    private static void testClonedSectionBlockEntitiesFastPath() throws Exception {
        Class<?> mixinClass = Class.forName("io.github.stannummc.stannum.mixin.embeddium.ClonedSectionBlockEntitiesMixin");
        Method copyMethod = mixinClass.getDeclaredMethod("stannum$fastCopyBlockEntities",
                LevelChunk.class, SectionPos.class, CallbackInfoReturnable.class);
        copyMethod.setAccessible(true);

        LevelChunk chunk = (LevelChunk) UNSAFE.allocateInstance(LevelChunk.class);
        Map<BlockPos, BlockEntity> beMap = new LinkedHashMap<>();
        setChunkBlockEntitiesMap(chunk, beMap);

        SectionPos targetSection = SectionPos.m_123196_(new ChunkPos(-2, 3), -4);
        var emptyCb = new CallbackInfoReturnable<Int2ReferenceMap<BlockEntity>>("copyBlockEntities", true);
        copyMethod.invoke(null, chunk, targetSection, emptyCb);
        check(emptyCb.isCancelled() && emptyCb.getReturnValue() == null,
                "Empty chunk blockEntities map must return null with 0 BoundingBox/Iterator allocations");

        BlockEntity targetBe1 = (BlockEntity) UNSAFE.allocateInstance(DummyBlockEntity.class);
        BlockEntity targetBe2 = (BlockEntity) UNSAFE.allocateInstance(DummyBlockEntity.class);
        BlockEntity otherSectionBe = (BlockEntity) UNSAFE.allocateInstance(DummyBlockEntity.class);
        // Section (-2, -4, 3) spans X: [-32..-17], Y: [-64..-49], Z: [48..63]
        BlockPos p1 = new BlockPos(-32, -64, 48);
        BlockPos p2 = new BlockPos(-17, -49, 63);
        BlockPos pOutsideLow = new BlockPos(-32, -65, 48);
        BlockPos pOutsideHigh = new BlockPos(-17, -48, 63);
        beMap.put(p1, targetBe1);
        beMap.put(p2, targetBe2);
        beMap.put(pOutsideLow, otherSectionBe);
        beMap.put(pOutsideHigh, otherSectionBe);

        var nonEmptyCb = new CallbackInfoReturnable<Int2ReferenceMap<BlockEntity>>("copyBlockEntities", true);
        copyMethod.invoke(null, chunk, targetSection, nonEmptyCb);
        Int2ReferenceMap<BlockEntity> copied = nonEmptyCb.getReturnValue();
        check(nonEmptyCb.isCancelled() && copied != null && copied.size() == 2,
                "Expected exactly 2 matching section BlockEntities, got " + (copied == null ? -1 : copied.size()));
        int idx1 = (((p1.m_123342_() & 15) << 8) | ((p1.m_123343_() & 15) << 4) | (p1.m_123341_() & 15));
        int idx2 = (((p2.m_123342_() & 15) << 8) | ((p2.m_123343_() & 15) << 4) | (p2.m_123341_() & 15));
        check(copied.get(idx1) == targetBe1 && copied.get(idx2) == targetBe2,
                "Copied BlockEntities must use WorldSlice.getLocalBlockIndex key encoding");
    }

    private static void testChlorideFastBlocksAndEmbeddiumPlusCompat() throws Exception {
        boolean expected = io.github.stannummc.stannum.compat.embeddium.EmbeddiumPlusCompat.canUseOnChestsChloride();
        Class<?> chlorideMixin = Class.forName("io.github.stannummc.stannum.mixin.embeddiumplus.ChlorideFastBlocksMixin");
        Method injectMethod = chlorideMixin.getDeclaredMethod("stannum$fastCanUseOnChests", CallbackInfoReturnable.class);
        injectMethod.setAccessible(true);
        var cb = new CallbackInfoReturnable<Boolean>("canUseOnChests", true);
        injectMethod.invoke(null, cb);
        check(cb.isCancelled() && Boolean.valueOf(expected).equals(cb.getReturnValue()),
                "ChlorideFastBlocksMixin must cancel and return EmbeddiumPlusCompat.canUseOnChestsChloride()");
    }

    private static void testSliceCRealModJarsIfPresent() throws Exception {
        String defaultDir = TestPaths.fixtures().resolve("sliceC").toString();
        java.nio.file.Path sliceCDir = java.nio.file.Path.of(System.getProperty("stannum.sliceCDir", defaultDir));
        if (!java.nio.file.Files.isDirectory(sliceCDir)) {
            return;
        }

        ClassLoader baseLoader = ClientMountainLeavesMeshingSmokeTest.class.getClassLoader();
        for (String jarName : new String[]{
                "Ecliptic-Seasons-1.20.1-forge-0.15.5-all.jar",
                "Ecliptic-Seasons-1.20.1-forge-0.15.6-all.jar"
        }) {
            java.nio.file.Path esJar = sliceCDir.resolve(jarName);
            if (!java.nio.file.Files.isRegularFile(esJar)) {
                continue;
            }
            try (java.net.URLClassLoader jarOnlyLoader = new java.net.URLClassLoader(
                    new java.net.URL[]{esJar.toUri().toURL()}, null)) {
                BytecodeProbe jarProbe = BytecodeProbe.fromClassLoader(jarOnlyLoader);
                check(jarProbe.findMod("eclipticseasons") != null, "Expected eclipticseasons modId in " + jarName);
                check(!jarProbe.hasClass("com.teamtea.eclipticseasons.client.core.ModelManager"),
                        "0.15.x must not have legacy ModelManager: " + jarName);
                String extraMgr = "com.teamtea.eclipticseasons.client.core.ExtraModelManager";
                String colorsHandler = "com.teamtea.eclipticseasons.client.color.season.BiomeColorsHandler";
                check(jarProbe.hasField(extraMgr, "snowyModelsCache", "Ljava/util/Map;")
                                && jarProbe.hasField(extraMgr, "snowyModelsCache2", "Ljava/util/Map;")
                                && jarProbe.hasMethod(extraMgr, "<clinit>", "()V")
                                && jarProbe.hasMethod(extraMgr, "shouldRenderedWithSnowInside",
                                "(Lnet/minecraft/world/level/BlockAndTintGetter;"
                                        + "Lnet/minecraft/core/BlockPos;"
                                        + "Lnet/minecraft/world/level/block/state/BlockState;"
                                        + "Lnet/minecraft/core/BlockPos$MutableBlockPos;)"
                                        + "Lnet/minecraft/client/resources/model/BakedModel;")
                                && jarProbe.hasMethod(extraMgr, "shouldBlockAsSnowyState",
                                "(Lnet/minecraft/world/level/block/state/BlockState;"
                                        + "Lnet/minecraft/world/level/BlockAndTintGetter;"
                                        + "Lnet/minecraft/core/BlockPos$MutableBlockPos;)"
                                        + "Lnet/minecraft/world/level/block/state/BlockState;"),
                        "EclipticSeasonsExtraModelMixin contract mismatch on " + jarName);
                check(jarProbe.hasMethod(colorsHandler, "fixColor",
                                "([Lcom/teamtea/eclipticseasons/api/constant/solar/color/leaves/LeaveColor;"
                                        + "Lnet/minecraft/core/BlockPos;"
                                        + "Lcom/teamtea/eclipticseasons/api/constant/solar/SolarTerm;I)I"),
                        "BiomeColorsHandler.fixColor descriptor mismatch on " + jarName);

                // Verify zero broken MethodInsnNode / FieldInsnNode / @Shadow links on 0.15.x
                java.net.URL stannumUrl = EclipticSeasonsCompat.class.getProtectionDomain().getCodeSource().getLocation();
                java.net.URL mcUrl = BlockPos.class.getProtectionDomain().getCodeSource().getLocation();
                try (java.net.URLClassLoader link015Loader = new java.net.URLClassLoader(
                        new java.net.URL[]{stannumUrl, esJar.toUri().toURL(), mcUrl}, null)) {
                    BytecodeProbe link015Probe = BytecodeProbe.fromClassLoader(link015Loader);
                    verifyMixinCleanLinkage(link015Probe,
                            "io.github.stannummc.stannum.mixin.eclipticseasons.EclipticSeasonsColorMixin",
                            colorsHandler,
                            "com.teamtea.eclipticseasons.");
                    verifyMixinCleanLinkage(link015Probe,
                            "io.github.stannummc.stannum.mixin.eclipticseasons.EclipticSeasonsExtraModelMixin",
                            extraMgr,
                            "com.teamtea.eclipticseasons.");
                }

                // Verify MethodHandle resolution in EclipticSeasonsCompat$Bridge against 0.15.x (where CommonConfig$Season.snowyWinter is absent)
                ClassLoader compat015Loader = new ClassLoader(baseLoader) {
                    @Override
                    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                        if (name.startsWith("com.teamtea.eclipticseasons.")) {
                            Class<?> c = findLoadedClass(name);
                            if (c == null) {
                                String res = name.replace('.', '/') + ".class";
                                try (var in = jarOnlyLoader.getResourceAsStream(res)) {
                                    if (in == null) {
                                        throw new ClassNotFoundException(name);
                                    }
                                    byte[] b = in.readAllBytes();
                                    c = defineClass(name, b, 0, b.length);
                                } catch (java.io.IOException ioe) {
                                    throw new ClassNotFoundException(name, ioe);
                                }
                            }
                            if (resolve) resolveClass(c);
                            return c;
                        }
                        if (name.startsWith("io.github.stannummc.stannum.compat.eclipticseasons.EclipticSeasonsCompat")) {
                            Class<?> c = findLoadedClass(name);
                            if (c == null) {
                                String res = name.replace('.', '/') + ".class";
                                try (var in = baseLoader.getResourceAsStream(res)) {
                                    if (in == null) {
                                        throw new ClassNotFoundException(name);
                                    }
                                    byte[] b = in.readAllBytes();
                                    c = defineClass(name, b, 0, b.length);
                                } catch (java.io.IOException ioe) {
                                    throw new ClassNotFoundException(name, ioe);
                                }
                            }
                            if (resolve) resolveClass(c);
                            return c;
                        }
                        return super.loadClass(name, resolve);
                    }
                };
                Class<?> compat015 = Class.forName("io.github.stannummc.stannum.compat.eclipticseasons.EclipticSeasonsCompat", true, compat015Loader);
                check((Boolean) compat015.getMethod("isPresent").invoke(null),
                        "EclipticSeasonsCompat.isPresent() must be true on " + jarName);
                // Calling isReady / isSnowyWinter / isLeavesSeasonalColorEnabled exercises Bridge.<clinit> and readSnapshot cleanly
                check(!(Boolean) compat015.getMethod("isReady").invoke(null),
                        "Unloaded ForgeConfigSpec on " + jarName + " must report isReady() == false without NoSuchFieldError");
                check((Boolean) compat015.getMethod("isSnowyWinter").invoke(null),
                        "Unloaded config fallback must conservatively return snowyWinter=true on " + jarName);
            }
        }

        java.nio.file.Path chlorideJar = sliceCDir.resolve("chloride-FORGE-mc1.20.1-v1.8.1.jar");
        if (java.nio.file.Files.isRegularFile(chlorideJar)) {
            java.net.URL stannumUrl = EclipticSeasonsCompat.class.getProtectionDomain().getCodeSource().getLocation();
            try (java.net.URLClassLoader chlLoader = new java.net.URLClassLoader(
                    new java.net.URL[]{stannumUrl, chlorideJar.toUri().toURL()}, null)) {
                BytecodeProbe chlProbe = BytecodeProbe.fromClassLoader(chlLoader);
                check(chlProbe.findMod("chloride") != null, "Expected chloride modId in mods.toml");
                check(chlProbe.hasMethod("me.srrapero720.chloride.impl.FastBlocks", "canUseOnChests", "()Z"),
                        "Expected FastBlocks.canUseOnChests()Z in Chloride 1.8.1");
                verifyMixinCleanLinkage(chlProbe,
                        "io.github.stannummc.stannum.mixin.embeddiumplus.ChlorideFastBlocksMixin",
                        "me.srrapero720.chloride.impl.FastBlocks",
                        "me.srrapero720.chloride.");
            }
        }
    }

    private static void verifyMixinCleanLinkage(
            BytecodeProbe probe, String mixinName, String targetName, String requiredModPrefix
    ) {
        var mixin = probe.findClass(mixinName);
        check(mixin != null, "Missing compiled Mixin: " + mixinName);
        check(probe.hasClass(targetName), "Missing target class: " + targetName);
        if (mixin.fields != null) {
            for (var f : mixin.fields) {
                if (hasShadowAnnotation(f.visibleAnnotations) || hasShadowAnnotation(f.invisibleAnnotations)) {
                    check(probe.hasField(targetName, f.name, f.desc),
                            "Broken @Shadow field in " + mixinName + ": " + f.name + " " + f.desc);
                }
            }
        }
        if (mixin.methods != null) {
            for (var m : mixin.methods) {
                if (hasShadowAnnotation(m.visibleAnnotations) || hasShadowAnnotation(m.invisibleAnnotations)) {
                    check(probe.hasMethod(targetName, m.name, m.desc),
                            "Broken @Shadow method in " + mixinName + ": " + m.name + m.desc);
                }
                if (m.instructions == null) continue;
                for (var insn = m.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof org.objectweb.asm.tree.MethodInsnNode mi) {
                        if (mi.owner.startsWith("java/") || mi.owner.startsWith("org/spongepowered/")
                                || mi.owner.equals(mixin.name)) {
                            continue;
                        }
                        String owner = mi.owner.replace('/', '.');
                        if (owner.startsWith(requiredModPrefix) || owner.startsWith("io.github.stannummc.stannum.")) {
                            check(probe.hasClass(owner), "Missing class in " + mixinName + ": " + owner);
                        }
                        if (probe.hasClass(owner)) {
                            check(hasMethodInHierarchy(probe, owner, mi.name, mi.desc, new java.util.LinkedHashSet<>()),
                                    "Broken call in " + mixinName + ": " + owner + "." + mi.name + mi.desc);
                        }
                    } else if (insn instanceof org.objectweb.asm.tree.FieldInsnNode fi) {
                        if (fi.owner.startsWith("java/") || fi.owner.equals(mixin.name)) {
                            continue;
                        }
                        String owner = fi.owner.replace('/', '.');
                        if (owner.startsWith(requiredModPrefix) || owner.startsWith("io.github.stannummc.stannum.")) {
                            check(probe.hasClass(owner), "Missing class in " + mixinName + ": " + owner);
                        }
                        if (probe.hasClass(owner)) {
                            check(hasFieldInHierarchy(probe, owner, fi.name, fi.desc, new java.util.LinkedHashSet<>()),
                                    "Broken field in " + mixinName + ": " + owner + "." + fi.name + ":" + fi.desc);
                        }
                    }
                }
            }
        }
    }

    private static boolean hasMethodInHierarchy(
            BytecodeProbe probe, String cls, String name, String desc, java.util.Set<String> seen
    ) {
        if (cls == null || cls.startsWith("java.") || !seen.add(cls)) return false;
        var node = probe.findClass(cls);
        if (node == null || probe.hasMethod(cls, name, desc)) return true;
        if (node.superName != null && hasMethodInHierarchy(probe, node.superName.replace('/', '.'), name, desc, seen)) {
            return true;
        }
        if (node.interfaces != null) {
            for (String itf : node.interfaces) {
                if (hasMethodInHierarchy(probe, itf.replace('/', '.'), name, desc, seen)) return true;
            }
        }
        return false;
    }

    private static boolean hasFieldInHierarchy(
            BytecodeProbe probe, String cls, String name, String desc, java.util.Set<String> seen
    ) {
        if (cls == null || cls.startsWith("java.") || !seen.add(cls)) return false;
        var node = probe.findClass(cls);
        if (node == null || probe.hasField(cls, name, desc)) return true;
        if (node.superName != null && hasFieldInHierarchy(probe, node.superName.replace('/', '.'), name, desc, seen)) {
            return true;
        }
        if (node.interfaces != null) {
            for (String itf : node.interfaces) {
                if (hasFieldInHierarchy(probe, itf.replace('/', '.'), name, desc, seen)) return true;
            }
        }
        return false;
    }

    private static boolean hasShadowAnnotation(List<org.objectweb.asm.tree.AnnotationNode> anns) {
        if (anns == null) return false;
        for (var a : anns) {
            if ("Lorg/spongepowered/asm/mixin/Shadow;".equals(a.desc)) return true;
        }
        return false;
    }

    private static ChunkJobCollector createFakeCollector(int budget, List<Object> submitted) {
        return new FakeCollector(budget, submitted);
    }

    private static BiomeSlice createFakeUniformBiomeSlice(Holder<Biome>[] ref) throws Exception {
        FakeBiomeSlice slice = (FakeBiomeSlice) UNSAFE.allocateInstance(FakeBiomeSlice.class);
        slice.ref = ref;
        return slice;
    }

    private static final class FakeCollector extends ChunkJobCollector
            implements io.github.stannummc.stannum.mixin.embeddium.ChunkJobCollectorAccess {
        private final int budget;
        private final List<Object> submitted;

        FakeCollector(int budget, List<Object> submitted) {
            super(budget, r -> {});
            this.budget = budget;
            this.submitted = submitted;
        }

        @Override
        public boolean canOffer() {
            return true;
        }

        @Override
        public int stannum$getBudget() {
            return budget;
        }

        @Override
        @SuppressWarnings({"unchecked", "rawtypes"})
        public List stannum$getSubmitted() {
            return submitted;
        }
    }

    private static final class FakeBiomeSlice extends BiomeSlice implements UniformBiomeSliceAccess {
        Holder<Biome>[] ref;

        @Override
        public Holder<Biome> stannum$getUniformBiome() {
            return ref[0];
        }
    }

    private static final class DummyBlockEntity extends BlockEntity {
        DummyBlockEntity() {
            super(null, BlockPos.f_121853_, null);
        }
    }

    private static Biome fakeBiome(BiomeSpecialEffects.GrassColorModifier modifier) throws Exception {
        BiomeSpecialEffects effects = (BiomeSpecialEffects) UNSAFE.allocateInstance(BiomeSpecialEffects.class);
        for (Field f : BiomeSpecialEffects.class.getDeclaredFields()) {
            if (f.getType() == BiomeSpecialEffects.GrassColorModifier.class) {
                f.setAccessible(true);
                f.set(effects, modifier);
            }
        }
        Biome biome = (Biome) UNSAFE.allocateInstance(Biome.class);
        field(Biome.class, "f_47443_").set(biome, effects);
        return biome;
    }

    private static void setChunkBlockEntitiesMap(LevelChunk chunk, Map<BlockPos, BlockEntity> map) throws Exception {
        Field f = field(LevelChunk.class, "f_187610_");
        UNSAFE.putObject(chunk, UNSAFE.objectFieldOffset(f), map);
    }

    private static BlockState fakeBlockState(Block block, boolean air) throws Exception {
        BlockState state = (BlockState) UNSAFE.allocateInstance(BlockState.class);
        Field ownerField = StateHolder.class.getDeclaredField("f_61112_");
        Field airField = BlockBehaviour.BlockStateBase.class.getDeclaredField("f_60596_");
        UNSAFE.putObject(state, UNSAFE.objectFieldOffset(ownerField), block);
        UNSAFE.putBoolean(state, UNSAFE.objectFieldOffset(airField), air);
        return state;
    }

    private static void widenForgeAtClass(String hostClassName, String targetClassName) throws Exception {
        ClassLoader loader = ClientMountainLeavesMeshingSmokeTest.class.getClassLoader();
        String res = targetClassName.replace('.', '/') + ".class";
        byte[] raw;
        try (var in = loader.getResourceAsStream(res)) {
            if (in == null) {
                return;
            }
            raw = in.readAllBytes();
        }
        org.objectweb.asm.tree.ClassNode cn = new org.objectweb.asm.tree.ClassNode();
        new org.objectweb.asm.ClassReader(raw).accept(cn, 0);
        if ((cn.access & org.objectweb.asm.Opcodes.ACC_PUBLIC) != 0) {
            return;
        }
        cn.access = (cn.access & ~(org.objectweb.asm.Opcodes.ACC_PRIVATE | org.objectweb.asm.Opcodes.ACC_PROTECTED))
                | org.objectweb.asm.Opcodes.ACC_PUBLIC;
        for (var mn : cn.methods) {
            mn.access = (mn.access & ~(org.objectweb.asm.Opcodes.ACC_PRIVATE | org.objectweb.asm.Opcodes.ACC_PROTECTED))
                    | org.objectweb.asm.Opcodes.ACC_PUBLIC;
        }
        for (var inner : cn.innerClasses) {
            if (inner.name.equals(cn.name)) {
                inner.access = (inner.access & ~(org.objectweb.asm.Opcodes.ACC_PRIVATE | org.objectweb.asm.Opcodes.ACC_PROTECTED))
                        | org.objectweb.asm.Opcodes.ACC_PUBLIC;
            }
        }
        org.objectweb.asm.ClassWriter cw = new org.objectweb.asm.ClassWriter(0);
        cn.accept(cw);
        Class<?> host = Class.forName(hostClassName, false, loader);
        MethodHandles.privateLookupIn(host, MethodHandles.lookup()).defineClass(cw.toByteArray());
    }

    private static Object allocateSubclassInstance(Class<?> abstractType) throws Exception {
        // Use ASM to spin a minimal concrete subclass in-memory so abstract package-private @Mixin classes can be instantiated.
        String superInternal = abstractType.getName().replace('.', '/');
        String subName = abstractType.getName() + "$SmokeTestImpl";
        String subInternal = subName.replace('.', '/');
        org.objectweb.asm.ClassWriter cw = new org.objectweb.asm.ClassWriter(0);
        cw.visit(org.objectweb.asm.Opcodes.V17, org.objectweb.asm.Opcodes.ACC_FINAL,
                subInternal, null, superInternal, null);
        var mv = cw.visitMethod(org.objectweb.asm.Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        mv.visitCode();
        mv.visitVarInsn(org.objectweb.asm.Opcodes.ALOAD, 0);
        mv.visitMethodInsn(org.objectweb.asm.Opcodes.INVOKESPECIAL, superInternal, "<init>", "()V", false);
        mv.visitInsn(org.objectweb.asm.Opcodes.RETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
        cw.visitEnd();
        byte[] bytes = cw.toByteArray();
        Class<?> subClass = MethodHandles.privateLookupIn(abstractType, MethodHandles.lookup()).defineClass(bytes);
        return UNSAFE.allocateInstance(subClass);
    }

    private static Field field(Class<?> owner, String name) throws ReflectiveOperationException {
        Class<?> cur = owner;
        while (cur != null && cur != Object.class) {
            try {
                Field f = cur.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
                cur = cur.getSuperclass();
            }
        }
        throw new NoSuchFieldException(owner.getName() + "." + name);
    }

    private static void setStaticField(Class<?> owner, String name, Object value) throws Exception {
        Field f = owner.getDeclaredField(name);
        UNSAFE.putObject(UNSAFE.staticFieldBase(f), UNSAFE.staticFieldOffset(f), value);
    }

    private static final class UnsafeBridge {
        private final Object instance;
        private final Method allocateInstance;
        private final Method objectFieldOffset;
        private final Method staticFieldBase;
        private final Method staticFieldOffset;
        private final Method putObject;
        private final Method putBoolean;

        private UnsafeBridge(Object instance, Class<?> type) throws ReflectiveOperationException {
            this.instance = instance;
            this.allocateInstance = type.getMethod("allocateInstance", Class.class);
            this.objectFieldOffset = type.getMethod("objectFieldOffset", Field.class);
            this.staticFieldBase = type.getMethod("staticFieldBase", Field.class);
            this.staticFieldOffset = type.getMethod("staticFieldOffset", Field.class);
            this.putObject = type.getMethod("putObject", Object.class, long.class, Object.class);
            this.putBoolean = type.getMethod("putBoolean", Object.class, long.class, boolean.class);
        }

        static UnsafeBridge resolve() {
            try {
                Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
                Field f = unsafeType.getDeclaredField("theUnsafe");
                f.setAccessible(true);
                return new UnsafeBridge(f.get(null), unsafeType);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
        }

        Object allocateInstance(Class<?> cls) throws Exception {
            return allocateInstance.invoke(instance, cls);
        }

        long objectFieldOffset(Field f) throws Exception {
            return (Long) objectFieldOffset.invoke(instance, f);
        }

        Object staticFieldBase(Field f) throws Exception {
            return staticFieldBase.invoke(instance, f);
        }

        long staticFieldOffset(Field f) throws Exception {
            return (Long) staticFieldOffset.invoke(instance, f);
        }

        void putObject(Object target, long offset, Object value) throws Exception {
            putObject.invoke(instance, target, offset, value);
        }

        void putBoolean(Object target, long offset, boolean value) throws Exception {
            putBoolean.invoke(instance, target, offset, value);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static final class PlainBlockGetter implements BlockGetter {
        @Override
        public BlockEntity m_7702_(BlockPos pos) {
            return null;
        }

        @Override
        public BlockState m_8055_(BlockPos pos) {
            return null;
        }

        @Override
        public FluidState m_6425_(BlockPos pos) {
            return null;
        }

        @Override
        public int m_141928_() {
            return 384;
        }

        @Override
        public int m_141937_() {
            return -64;
        }
    }
}
