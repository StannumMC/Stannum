package io.github.stannummc.stannum.engine;

import io.github.stannummc.stannum.compat.xaero.XaeroCaveStabilizer;
import io.github.stannummc.stannum.compat.xaero.XaeroFastMapCompat;

import java.util.List;

import static io.github.stannummc.stannum.engine.MixinModules.matchesBody;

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
                                && p.hasField("net.minecraft.client.multiplayer.ClientLevel", "connection",
                                "Lnet/minecraft/client/multiplayer/ClientPacketListener;")
                                && p.hasMethod("net.minecraft.client.multiplayer.ClientLevel", "disconnect", "()V"))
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
                                "net/minecraft/world/level/block/state/BlockState", "getLightEmission", "()I")
                                && p.hasMethod("xaero.map.MapWriter", "requestCachedColoursClear", "()V"))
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
                                "net/minecraft/world/entity/Entity", "isInvisibleTo",
                                "(Lnet/minecraft/world/entity/player/Player;)Z"))
                .mixin("XaeroMinimapFastHighlighterMixin", XaeroFastMapCompat.PROPERTY, XaeroFastMapPatcher::matchesMinimap)
                .build();
    }

    static MixinModule shoulderSurfing() {
        String camera = "com.github.exopandora.shouldersurfing.client.ShoulderSurfingCamera";
        String impl = "com.github.exopandora.shouldersurfing.client.ShoulderSurfingImpl";
        String config = "com.github.exopandora.shouldersurfing.config.Config";
        String clientConfig = config + "$ClientConfig";
        String dynOffsets5 = "com.github.exopandora.shouldersurfing.client.event.handler.ComputeTargetCameraOffsetEventHandlerImpl$DynamicOffsets";
        String aiming5 = "com.github.exopandora.shouldersurfing.client.event.handler.ComputePlayerAimStateEventHandlerImpl";
        String crosshair5 = "com.github.exopandora.shouldersurfing.client.renderer.CrosshairRenderer";
        String api5 = "com.github.exopandora.shouldersurfing.api.client.IShoulderSurfing";
        String picker5 = "com.github.exopandora.shouldersurfing.api.client.world.phys.IObjectPicker";
        String cameraConfig5 = "com.github.exopandora.shouldersurfing.config.CameraConfig";
        String crosshairConfig5 = "com.github.exopandora.shouldersurfing.config.CrosshairConfig";
        String calcOffsetsDesc = "(Lnet/minecraft/client/Camera;Lnet/minecraft/world/entity/Entity;"
                + "Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/world/phys/Vec3;)"
                + "Lnet/minecraft/world/phys/Vec3;";

        return MixinModule.forMod("shouldersurfing", "shouldersurfing",
                        "Shoulder Surfing Reloaded", "shouldersurfing")
                .aliasProperty("stannum.module.mod_compat")
                .anchors(camera, impl, dynOffsets5, crosshair5, aiming5)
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
        String colorsHandler = "com.teamtea.eclipticseasons.client.color.season.BiomeColorsHandler";
        String clientRenderer = "com.teamtea.eclipticseasons.config.ClientConfig$Renderer";
        String boolSpec = "Lnet/neoforged/neoforge/common/ModConfigSpec$BooleanValue;";

        return MixinModule.forMod("eclipticseasons", "eclipticseasons", "Ecliptic Seasons", "eclipticseasons")
                .aliasProperty("stannum.module.mod_compat")
                .anchors(modelManager, extraModelManager, mapChecker, colorsHandler)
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
                .group(List.of("EclipticSeasonsExtraModelMixin"),
                        "stannum.eclipticFastModels", p ->
                        matchesBody(p, "com.teamtea.eclipticseasons.client.core.ExtraModelManager", "getSnowLayerModel",
                                        "30cb95ad46d18c7458e16735f5a54772bd279d0fc22160409b19797a4960cd8b"))
                .build();
    }
}
