package io.github.stannummc.stannum.engine;

import io.github.stannummc.stannum.compat.MeteorParticleTrailPatcher;
import io.github.stannummc.stannum.compat.MeteorShowerTrailCompat;
import io.github.stannummc.stannum.compat.xaero.XaeroCaveStabilizer;
import io.github.stannummc.stannum.compat.xaero.XaeroFastMapCompat;
import io.github.stannummc.stannum.engine.worldgen.BiomeClimateBoxingPatcher;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.LdcInsnNode;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.variable;

final class ClientMixinModules {
    private ClientMixinModules() {}

    static MixinModule xaero() {
        String core = "xaero.map.core.XaeroWorldMapCore";
        String mapDim = "xaero.map.world.MapDimension";
        String saveLoad = "xaero.map.file.MapSaveLoad";
        String worldMap = "xaero.map.WorldMap";

        return MixinModule.forMod("xaeroworldmap", "xaero", "Xaero's World Map", "xaeroworldmap")
                .aliasProperty("stannum.module.xaero")
                .anchors(core, saveLoad, worldMap)
                .mixin("XaeroDisconnectMixin", p ->
                        p.hasMethod(core, "onPlayNetHandlerCleanup",
                                "(Lnet/minecraft/client/multiplayer/ClientPacketListener;)V")
                                && p.hasField("net.minecraft.client.multiplayer.ClientLevel", "f_104561_",
                                "Lnet/minecraft/client/multiplayer/ClientPacketListener;")
                                && p.hasMethod("net.minecraft.client.multiplayer.ClientLevel", "m_7462_", "()V"))
                .group(List.of("XaeroMapDimensionMixin", "XaeroMapSaveLoadMixin"),
                        "stannum.xaeroFastCacheQueue", p ->
                        p.hasField(mapDim, "regionsToCache", "Ljava/util/ArrayList;")
                                && p.hasField(worldMap, "LOGGER", "Lorg/apache/logging/log4j/Logger;")
                                && p.hasMethod(saveLoad, "toCacheContains",
                                "(Lxaero/map/region/LeveledRegion;)Z")
                                && p.hasMethod(saveLoad, "requestCache",
                                "(Lxaero/map/region/LeveledRegion;)V")
                                && p.hasMethod(saveLoad, "removeToCache",
                                "(Lxaero/map/world/MapDimension;I)Lxaero/map/region/LeveledRegion;")
                                && p.hasMethod(saveLoad, "removeToCache",
                                "(Lxaero/map/region/LeveledRegion;)V"))
                .mixin("XaeroWorldMapCaveMixin", "stannum.xaeroCaveStabilizer", p ->
                        p.hasField("xaero.map.MapWriter", "mapProcessor", "Lxaero/map/MapProcessor;")
                                && p.hasField("xaero.map.MapWriter", "writingLayer", "I")
                                && p.hasMethod("xaero.map.MapProcessor", "getCurrentCaveLayer", "()I")
                                && XaeroCaveStabilizer.hasSingleLongConstant(p,
                                "xaero.map.MapWriter", "onRender",
                                "(Lxaero/map/biome/BiomeColorCalculator;Lxaero/map/region/OverlayManager;)V",
                                XaeroCaveStabilizer.UPSTREAM_RENDER_BUDGET_NS_PER_MS))
                .mixin("XaeroWorldMapCaveStartMixin", "stannum.xaeroCaveStabilizer", p ->
                        p.hasMethod("xaero.map.misc.CaveStartCalculator", "getCaving",
                                "(DDDLnet/minecraft/world/level/Level;)I"))
                .mixin("XaeroWorldMapGlowMixin", "stannum.xaeroFastGlowCache", p ->
                        p.methodCallsOnce("xaero.map.MapWriter", "isGlowing",
                                "(Lnet/minecraft/world/level/block/state/BlockState;)Z",
                                "net/minecraft/world/level/block/state/BlockState", "m_60791_", "()I")
                                && p.hasMethod("xaero.map.MapWriter", "requestCachedColoursClear", "()V"))
                .mixin("XaeroTextureDecodeMixin", "stannum.xaeroMemoryTextureDecode", p ->
                        p.methodCallsOnce("xaero.map.MapWriter", "loadBlockColourFromTexture",
                                "(Lnet/minecraft/world/level/block/state/BlockState;ZLnet/minecraft/world/level/Level;"
                                        + "Lnet/minecraft/core/Registry;Lnet/minecraft/core/BlockPos;)I",
                                Opcodes.INVOKESTATIC, "javax.imageio.ImageIO", "read",
                                "(Ljava/io/InputStream;)Ljava/awt/image/BufferedImage;"))
                .mixin("XaeroWorldMapPaletteMixin", "stannum.xaeroFastPalette", p ->
                        p.hasField("xaero.map.palette.FastIntPalette", "indexHelper",
                                "Lit/unimi/dsi/fastutil/ints/Int2IntMap;")
                                && p.hasField("xaero.map.palette.FastIntPalette", "elements",
                                "Ljava/util/List;")
                                && p.methodCalls("xaero.map.palette.FastIntPalette", "add", "(I)I",
                                "java/util/List", "size", "()I"))
                .mixin("XaeroFastMapMixin", XaeroFastMapCompat.PROPERTY, XaeroFastMapPatcher::matchesWorldMap)
                .build();
    }

    static MixinModule xaeroMinimap() {
        String writer = "xaero.common.minimap.write.MinimapWriter";
        String session = "xaero.hud.minimap.module.MinimapSession";
        String processor = "xaero.common.minimap.MinimapProcessor";

        return MixinModule.forMod("xaerominimap", "xaerominimap", "Xaero's Minimap", "xaerominimap")
                .aliasProperty("stannum.module.xaero")
                .anchors(writer, "xaero.minimap.XaeroMinimap", "xaero.common.HudMod")
                .mixin("XaeroMinimapCaveMixin", "stannum.xaeroCaveStabilizer", p ->
                        p.hasField(writer, "loadingCaving", "I")
                                && p.hasField(writer, "lastCaving", "I")
                                && (p.hasMethod(writer, "getCaving", "(ZDDDLnet/minecraft/world/level/Level;)I")
                                || (p.hasMethod(writer, "getCaving", "(DDDLnet/minecraft/world/level/Level;)I")
                                && p.hasField(writer, "minimapSession", "Lxaero/hud/minimap/module/MinimapSession;")
                                && p.hasMethod(session, "getProcessor", "()Lxaero/common/minimap/MinimapProcessor;")
                                && p.hasMethod(processor, "isManualCaveMode", "()Z")))
                                && XaeroCaveStabilizer.hasSingleLongConstant(p,
                                writer, "onRender", "()V",
                                XaeroCaveStabilizer.UPSTREAM_RENDER_BUDGET_NS_PER_MS))
                .mixin("XaeroMinimapRadarMixin", "stannum.xaeroFastRadar", p ->
                        p.hasMethod("xaero.hud.minimap.radar.state.RadarStateUpdater", "update",
                                "(Lnet/minecraft/client/multiplayer/ClientLevel;Lnet/minecraft/world/entity/Entity;"
                                        + "Lnet/minecraft/world/entity/player/Player;)V")
                                && p.methodCallsOnce("xaero.hud.minimap.radar.state.RadarStateUpdater", "isInvisibleTo",
                                "(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/player/Player;)Z",
                                "net/minecraft/world/entity/Entity", "m_20177_",
                                "(Lnet/minecraft/world/entity/player/Player;)Z"))
                .mixin("XaeroMinimapFastHighlighterMixin", XaeroFastMapCompat.PROPERTY, XaeroFastMapPatcher::matchesMinimap)
                .build();
    }

    static MixinModule shoulderSurfing() {
        String camera = "com.github.exopandora.shouldersurfing.client.ShoulderSurfingCamera";
        String crosshair = "com.github.exopandora.shouldersurfing.client.CrosshairRenderer";
        String impl = "com.github.exopandora.shouldersurfing.client.ShoulderSurfingImpl";
        String config = "com.github.exopandora.shouldersurfing.config.Config";
        String clientConfig = config + "$ClientConfig";
        String dynOffsets5 = "com.github.exopandora.shouldersurfing.client.event.handler.ComputeTargetCameraOffsetEventHandlerImpl$DynamicOffsets";
        String aiming5 = "com.github.exopandora.shouldersurfing.client.event.handler.ComputePlayerAimStateEventHandlerImpl";
        String crosshair5 = "com.github.exopandora.shouldersurfing.client.renderer.CrosshairRenderer";
        String api5 = "com.github.exopandora.shouldersurfing.api.client.IShoulderSurfing";
        String picker5 = "com.github.exopandora.shouldersurfing.api.client.world.phys.IObjectPicker";
        String pred5 = "com.github.exopandora.shouldersurfing.api.client.world.phys.BlockCollisionPredicate";
        String cameraConfig5 = "com.github.exopandora.shouldersurfing.config.CameraConfig";
        String crosshairConfig5 = "com.github.exopandora.shouldersurfing.config.CrosshairConfig";
        String calcOffsetsDesc = "(Lnet/minecraft/client/Camera;Lnet/minecraft/world/entity/Entity;"
                + "Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/world/phys/Vec3;)"
                + "Lnet/minecraft/world/phys/Vec3;";

        return MixinModule.forMod("shouldersurfing", "shouldersurfing",
                        "Shoulder Surfing Reloaded", "shouldersurfing")
                .aliasProperty("stannum.module.mod_compat")
                .anchors(camera, impl, dynOffsets5, crosshair5, aiming5)
                .mixin("ShoulderSurfingCameraMixin", "stannum.shoulderSurfingFastCollision", p ->
                        p.hasMethod(camera, "calcDynamicOffsets", calcOffsetsDesc)
                                && p.methodCallsOnce(camera, "calcDynamicOffsets", calcOffsetsDesc,
                                "net/minecraft/world/level/BlockGetter", "m_45547_",
                                "(Lnet/minecraft/world/level/ClipContext;)Lnet/minecraft/world/phys/BlockHitResult;"))
                .mixin("ShoulderSurfingCrosshairMixin", "stannum.shoulderSurfingSkipStaticObstruction", p ->
                        p.hasField(crosshair, "instance",
                                "Lcom/github/exopandora/shouldersurfing/client/ShoulderSurfingImpl;")
                                && p.hasField(crosshair, "crosshairOffset",
                                "Lcom/github/exopandora/shouldersurfing/math/Vec2f;")
                                && p.hasMethod(crosshair, "isCrosshairDynamic",
                                "(Lnet/minecraft/world/entity/Entity;)Z")
                                && p.hasMethod(crosshair, "updateDynamicRaytrace",
                                "(Lnet/minecraft/client/Camera;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;F)V")
                                && p.hasMethod(impl, "isShoulderSurfing", "()Z")
                                && p.hasMethod(impl, "isAiming", "()Z")
                                && p.hasField(config, "CLIENT",
                                "Lcom/github/exopandora/shouldersurfing/config/Config$ClientConfig;")
                                && p.hasMethod(clientConfig, "getShowObstructionCrosshair", "()Z")
                                && p.hasMethod(clientConfig, "showObstructionIndicatorWhenAiming", "()Z"))
                .mixin("ShoulderSurfing5DynamicOffsetsMixin", "stannum.shoulderSurfingFastCollision", p ->
                        p.hasMethod(dynOffsets5, "calcDynamicOffsets", calcOffsetsDesc)
                                && p.hasMethod(dynOffsets5, "getBlockCollisionPredicate",
                                "()Lcom/github/exopandora/shouldersurfing/api/client/world/phys/BlockCollisionPredicate;")
                                && p.hasMethod(api5, "getInstance",
                                "()Lcom/github/exopandora/shouldersurfing/api/client/IShoulderSurfing;")
                                && p.hasMethod(api5, "getObjectPicker",
                                "()Lcom/github/exopandora/shouldersurfing/api/client/world/phys/IObjectPicker;")
                                && p.hasMethod(picker5, "clip",
                                "(Lnet/minecraft/world/level/BlockGetter;"
                                        + "Lnet/minecraft/world/level/ClipContext;"
                                        + "Lcom/github/exopandora/shouldersurfing/api/client/world/phys/BlockCollisionPredicate;)"
                                        + "Lnet/minecraft/world/phys/BlockHitResult;"))
                .mixin("ShoulderSurfing5CollisionCacheMixin", "stannum.shoulderSurfingFastCollision", p ->
                        p.hasMethod(camera, "hasNoCollision",
                                "(Lnet/minecraft/world/level/block/state/BlockState;"
                                        + "Lnet/minecraft/world/level/BlockGetter;"
                                        + "Lnet/minecraft/core/BlockPos;)Z")
                                && p.hasField(config, "CLIENT",
                                "Lcom/github/exopandora/shouldersurfing/config/Config$ClientConfig;")
                                && p.hasMethod(clientConfig, "getCameraConfig",
                                "()Lcom/github/exopandora/shouldersurfing/config/CameraConfig;")
                                && p.hasMethod(cameraConfig5, "getNonCollidableBlocks", "()Ljava/util/List;"))
                .mixin("ShoulderSurfing5CrosshairMixin", "stannum.shoulderSurfingSkipStaticObstruction", p ->
                        p.hasMethod(crosshair5, "computeCrosshairOffset",
                                "(Lcom/github/exopandora/shouldersurfing/api/client/IShoulderSurfing;"
                                        + "Lnet/minecraft/client/Camera;"
                                        + "Lorg/joml/Matrix4f;"
                                        + "Lorg/joml/Matrix4f;"
                                        + "ZF)Lcom/github/exopandora/shouldersurfing/api/math/Vec2f;")
                                && p.hasMethod(api5, "isAiming", "()Z")
                                && p.hasField(config, "CLIENT",
                                "Lcom/github/exopandora/shouldersurfing/config/Config$ClientConfig;")
                                && p.hasMethod(clientConfig, "getCrosshairConfig",
                                "()Lcom/github/exopandora/shouldersurfing/config/CrosshairConfig;")
                                && p.hasMethod(crosshairConfig5, "isObstructionIndicatorEnabled", "()Z")
                                && p.hasMethod(crosshairConfig5, "isObstructionIndicatorOnlyShownWhenAiming", "()Z"))
                .mixin("ShoulderSurfing5AimingMixin", "stannum.shoulderSurfingFastAiming", p ->
                        p.hasMethod(aiming5, "isAdaptiveItemStack",
                                "(Lnet/minecraft/world/item/ItemStack;Ljava/util/List;Ljava/util/List;)Z"))
                .build();
    }

    static MixinModule eclipticSeasons() {
        String mapChecker = "com.teamtea.eclipticseasons.common.core.map.MapChecker";
        String modelManager = "com.teamtea.eclipticseasons.client.core.ModelManager";
        String extraModelManager = "com.teamtea.eclipticseasons.client.core.ExtraModelManager";
        String snowyWrapper = "com.teamtea.eclipticseasons.client.model.SnowyBakedModelWrapper";
        String colorsHandler = "com.teamtea.eclipticseasons.client.color.season.BiomeColorsHandler";
        String commonRoot = "com.teamtea.eclipticseasons.config.CommonConfig";
        String commonSeason = "com.teamtea.eclipticseasons.config.CommonConfig$Season";
        String commonSnow = "com.teamtea.eclipticseasons.config.CommonConfig$Snow";
        String clientRenderer = "com.teamtea.eclipticseasons.config.ClientConfig$Renderer";
        String boolSpec = "Lnet/minecraftforge/common/ForgeConfigSpec$BooleanValue;";

        return MixinModule.forMod("eclipticseasons", "eclipticseasons", "Ecliptic Seasons", "eclipticseasons")
                .aliasProperty("stannum.module.mod_compat")
                .anchors(modelManager, extraModelManager, mapChecker, colorsHandler)
                .serverGroup(List.of("RandomTickCropGuardMixin"), RandomBlockTickPatcher.PROPERTY,
                        RandomBlockTickPatcher::hasCropGuard)
                .mixin("EclipticSeasonsMapCheckerMixin", p ->
                        p.hasField(mapChecker, "blockTypeCache", "Ljava/util/Map;")
                                && p.hasMethod(mapChecker, "<clinit>", "()V"))
                .mixin("EclipticSeasonsModelMixin", "stannum.eclipticFastModels", p ->
                        p.hasClass(snowyWrapper)
                                && (p.hasField(commonSeason, "snowyWinter", boolSpec)
                                || p.hasField(commonSnow, "snowyWinter", boolSpec)
                                || p.hasMethod(commonRoot, "isSnowyWinter", "()Z"))
                                && p.hasField(clientRenderer, "flowerOnGrass", boolSpec)
                                && p.hasMethod("com.teamtea.eclipticseasons.api.util.EclipticUtil",
                                "getNowSolarTerm",
                                "(Lnet/minecraft/world/level/Level;)"
                                        + "Lcom/teamtea/eclipticseasons/api/constant/solar/SolarTerm;")
                                && p.hasMethod(modelManager, "shouldCutoutMipped",
                                "(Lnet/minecraft/world/level/block/state/BlockState;)Z")
                                && p.hasMethod(modelManager, "cancelTop",
                                "(Lnet/minecraft/client/resources/model/BakedModel;"
                                        + "Lnet/minecraft/world/level/BlockAndTintGetter;"
                                        + "Lnet/minecraft/world/level/block/state/BlockState;"
                                        + "Lnet/minecraft/core/BlockPos;"
                                        + "Lnet/minecraft/core/Direction;"
                                        + "Lnet/minecraft/util/RandomSource;J"
                                        + "Ljava/util/List;)Ljava/util/List;")
                                && p.hasMethod(modelManager, "findModel",
                                "(Lnet/minecraft/world/level/BlockAndTintGetter;"
                                        + "Lnet/minecraft/core/BlockPos;"
                                        + "Lnet/minecraft/world/level/block/state/BlockState;"
                                        + "Lnet/minecraft/util/RandomSource;)"
                                        + "Lnet/minecraft/client/resources/model/BakedModel;"))
                .mixin("EclipticSeasonsExtraModelMixin", "stannum.eclipticFastModels", p ->
                        p.hasField(extraModelManager, "snowyModelsCache", "Ljava/util/Map;")
                                && p.hasField(extraModelManager, "snowyModelsCache2", "Ljava/util/Map;")
                                && p.hasMethod(extraModelManager, "<clinit>", "()V")
                                && (p.hasField(commonSnow, "snowyWinter", boolSpec)
                                || p.hasMethod(commonRoot, "isSnowyWinter", "()Z"))
                                && p.hasMethod(extraModelManager, "shouldRenderedWithSnowInside",
                                "(Lnet/minecraft/world/level/BlockAndTintGetter;"
                                        + "Lnet/minecraft/core/BlockPos;"
                                        + "Lnet/minecraft/world/level/block/state/BlockState;"
                                        + "Lnet/minecraft/core/BlockPos$MutableBlockPos;)"
                                        + "Lnet/minecraft/client/resources/model/BakedModel;")
                                && p.hasMethod(extraModelManager, "shouldBlockAsSnowyState",
                                "(Lnet/minecraft/world/level/block/state/BlockState;"
                                        + "Lnet/minecraft/world/level/BlockAndTintGetter;"
                                        + "Lnet/minecraft/core/BlockPos$MutableBlockPos;)"
                                        + "Lnet/minecraft/world/level/block/state/BlockState;"))
                .mixin("EclipticSeasonsColorMixin", "stannum.eclipticFastColors", p ->
                        p.hasField(clientRenderer, "seasonalGrassColorChange", boolSpec)
                                && p.hasField(colorsHandler, "GRASS_COLOR",
                                "Lnet/minecraft/world/level/ColorResolver;")
                                && p.hasField(colorsHandler, "FOLIAGE_COLOR",
                                "Lnet/minecraft/world/level/ColorResolver;")
                                && p.hasMethod(colorsHandler, "getSpruceColor",
                                "(Lnet/minecraft/world/level/block/state/BlockState;"
                                        + "Lnet/minecraft/world/level/BlockAndTintGetter;"
                                        + "Lnet/minecraft/core/BlockPos;I)I")
                                && p.hasMethod(colorsHandler, "getBirchColor",
                                "(Lnet/minecraft/world/level/block/state/BlockState;"
                                        + "Lnet/minecraft/world/level/BlockAndTintGetter;"
                                        + "Lnet/minecraft/core/BlockPos;I)I")
                                && p.hasMethod(colorsHandler, "getMangroveColor",
                                "(Lnet/minecraft/world/level/block/state/BlockState;"
                                        + "Lnet/minecraft/world/level/BlockAndTintGetter;"
                                        + "Lnet/minecraft/core/BlockPos;I)I")
                                && p.hasMethod(colorsHandler, "getLeavesColor",
                                "(I[Lcom/teamtea/eclipticseasons/api/constant/solar/color/leaves/LeaveColor;"
                                        + "Lnet/minecraft/core/BlockPos;)I")
                                && p.hasMethod(colorsHandler, "lambda$static$0",
                                "(Lnet/minecraft/world/level/biome/Biome;DD)I")
                                && p.hasMethod(colorsHandler, "lambda$static$1",
                                "(Lnet/minecraft/world/level/biome/Biome;DD)I")
                                && p.hasMethod("com.teamtea.eclipticseasons.client.util.ColorHelper",
                                "simplyMixColor", "(IFIF)I"))
                .mixin("BiomeClimateBoxingMixin", BiomeClimateBoxingPatcher.PROPERTY,
                        BiomeClimateBoxingPatcher::matchesClimateManager)
                .mixin("BiomeBaseTempZeroCirMixin", BiomeClimateBoxingPatcher.PROPERTY,
                        BiomeClimateBoxingPatcher::matchesBiomeBaseTemp)
                .build();
    }

    static MixinModule meteorShower() {
        String manager = "net.exmo.meteor_shower.server.ServerEntityManager";
        String sync = "(Lnet/minecraft/server/level/ServerPlayer;)V";
        return MixinModule.forMod("meteor_shower", "meteorshower", "Meteor Shower", "meteor_shower")
                .anchors(manager)
                .serverGroup(List.of("MeteorShowerLoginMixin"), "stannum.meteorShowerDeferredSync", probe ->
                        probe.hasMethod(manager, "syncStarsToPlayer", sync)
                                && probe.resolveMethod(manager, "lambda$onPlayerLoggedIn$1", sync, method -> {
                                    var body = BytecodeInstructions.of(method);
                                    return "lambda$onPlayerLoggedIn$1".equals(method.name)
                                            && body.code().length == 9 && body.jumpsTo(4, 8)
                                            && body.matches(0, List.of(
                                            node -> node instanceof LdcInsnNode ldc && Long.valueOf(1000).equals(ldc.cst),
                                            member(Opcodes.INVOKESTATIC, "java.lang.Thread", "sleep", "(J)V"),
                                            variable(Opcodes.ALOAD, 0),
                                            member(Opcodes.INVOKESTATIC, manager, "syncStarsToPlayer", sync)))
                                            && body.matches(4, List.of(opcode(Opcodes.GOTO)))
                                            && body.matches(5, List.of(
                                            variable(Opcodes.ASTORE, 1),
                                            member(Opcodes.INVOKESTATIC, "java.lang.Thread", "currentThread", "()Ljava/lang/Thread;"),
                                            member(Opcodes.INVOKEVIRTUAL, "java.lang.Thread", "interrupt", "()V")))
                                            && body.matches(8, List.of(opcode(Opcodes.RETURN)));
                                }) != null)
                .group(List.of("FallenStarEntityMixin", "OctoLevelRenderEventsMixin", "DefaultTrailBufferAccess"),
                        MeteorShowerTrailCompat.PROPERTY, MeteorShowerTrailCompat::matchesTrailContracts)
                .mixin("MeteorFrustumAccess", MeteorShowerTrailCompat.PROPERTY, p ->
                        MeteorShowerTrailCompat.matchesTrailContracts(p)
                                && p.hasMethod("net.minecraft.client.renderer.culling.Frustum", "m_113006_", "(DDDDDD)Z"))
                .mixin("MeteorTrailConfigManagerMixin", MeteorShowerTrailCompat.PROPERTY,
                        MeteorShowerTrailCompat::matchesConfigManagerContract)
                .mixin("MeteorParticleEngineHookMixin", MeteorShowerTrailCompat.PROPERTY,
                        MeteorParticleTrailPatcher::isCompatible)
                .build();
    }

    static MixinModule compassHud(String mod, String displayName, String mixin) {
        String handler = "com.chaosthedude." + mod + ".client.ClientEventHandler";
        String overlayEvent = "net.minecraftforge.client.event.RenderGuiOverlayEvent$Post";
        String render = "(Lnet/minecraftforge/client/event/RenderGuiOverlayEvent$Post;)V";
        return MixinModule.forMod(mod, mod, displayName, mod)
                .anchors(handler)
                .mixin(mixin, "stannum.compassHudOnce", p ->
                        p.hasMethod(handler, "onRenderTick", render)
                                && !p.methodCalls(handler, "onRenderTick", render,
                                overlayEvent, "getOverlay", "()Lnet/minecraftforge/client/gui/overlay/NamedGuiOverlay;")
                                && !p.methodCalls(handler, "onRenderTick", render,
                                "net.minecraftforge.client.event.RenderGuiOverlayEvent", "getOverlay",
                                "()Lnet/minecraftforge/client/gui/overlay/NamedGuiOverlay;"))
                .build();
    }
}
