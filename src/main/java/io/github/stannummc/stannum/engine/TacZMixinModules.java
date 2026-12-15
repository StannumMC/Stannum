package io.github.stannummc.stannum.engine;

import java.util.List;

final class TacZMixinModules {
    private TacZMixinModules() {}

    private static final String TACZ_PART_RENDER_9 =
            "(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/item/ItemDisplayContext;"
                    + "Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V";
    private static final String TACZ_PART_RENDER_10 =
            "(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/item/ItemDisplayContext;"
                    + "Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF"
                    + "Lnet/minecraft/client/renderer/MultiBufferSource;)V";

    private static final String TACZ_GUN_RENDER_6 =
            "(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/item/ItemStack;"
                    + "Lnet/minecraft/world/item/ItemDisplayContext;"
                    + "Lnet/minecraft/client/renderer/RenderType;II)V";
    private static final String TACZ_GUN_RENDER_11 =
            "(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/item/ItemStack;"
                    + "Lnet/minecraft/world/item/ItemDisplayContext;"
                    + "Lnet/minecraft/client/renderer/RenderType;IIFFFF"
                    + "Lnet/minecraft/client/renderer/MultiBufferSource;)V";

    static MixinModule tacz() {
        String deserializer = "com.tacz.guns.client.resource.pojo.model.CubesItem$Deserializer";
        String cubeBox = "com.tacz.guns.client.model.bedrock.BedrockCubeBox";
        String cubePerFace = "com.tacz.guns.client.model.bedrock.BedrockCubePerFace";
        String part = "com.tacz.guns.client.model.bedrock.BedrockPart";
        String funcPart = "com.tacz.guns.client.model.FunctionalBedrockPart";
        String interpolator = "com.tacz.guns.api.client.animation.interpolator.CustomInterpolator";
        String wrapper = "com.tacz.guns.client.renderer.item.GunItemRendererWrapper";
        String gunItem = "com.tacz.guns.item.ModernKineticGunItem";
        String gunAccessor = "com.tacz.guns.api.item.nbt.GunItemDataAccessor";
        String attItem = "com.tacz.guns.item.AttachmentItem";
        String attAccessor = "com.tacz.guns.api.item.nbt.AttachmentItemDataAccessor";
        String gunModel = "com.tacz.guns.client.model.BedrockGunModel";
        String renderHelper = "com.tacz.guns.util.RenderHelper";
        String display = "com.tacz.guns.client.resource.GunDisplayInstance";
        String tickAnim = "com.tacz.guns.client.event.TickAnimationEvent";
        String taczAnchor = "com.tacz.guns.client.resource.ClientAssetsManager";
        String soundMgr = "com.tacz.guns.client.resource.manager.SoundAssetsManager";
        String playEvent = "com.tacz.guns.client.event.PlayGunSoundEvent";
        String jsonMgr = "com.tacz.guns.resource.manager.JsonDataManager";
        String arCompat = "com.tacz.guns.compat.ar.ARCompat";

        String geomProp = "stannum.module.tacz_geometry";
        String cacheProp = "stannum.module.tacz_render_cache";
        String reloadProp = "stannum.module.tacz_legacy_reload";

        return MixinModule.forMod("tacz", "tacz", "Timeless and Classics Zero", "tacz")
                .anchors(gunItem, gunModel, taczAnchor)
                .mixin("TacZCubeDeserializerMixin", geomProp, p ->
                        p.hasMethod(deserializer, "deserialize",
                                "(Lcom/google/gson/JsonElement;Ljava/lang/reflect/Type;"
                                        + "Lcom/google/gson/JsonDeserializationContext;)"
                                        + "Lcom/tacz/guns/client/resource/pojo/model/CubesItem;"))
                .mixin("TacZCubeGeometryMixin", List.of(geomProp, "stannum.taczPackedGeometry"), p ->
                        p.hasClass("net.caffeinemc.mods.sodium.api.vertex.format.common.ModelVertex")
                                && p.hasField(arCompat, "LOADED", "Z")
                                && p.hasMethod(arCompat, "shouldAccelerate", "()Z")
                                && p.hasMethod(arCompat, "isAccelerated", "(Lcom/mojang/blaze3d/vertex/VertexConsumer;)Z")
                                && p.hasField(cubeBox, "polygons",
                                "[Lcom/tacz/guns/client/model/bedrock/BedrockPolygon;")
                                && p.hasMethod(cubeBox, "compile",
                                "(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;"
                                        + "Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V")
                                && p.hasField(cubePerFace, "polygons",
                                "[Lcom/tacz/guns/client/model/bedrock/BedrockPolygon;")
                                && p.hasMethod(cubePerFace, "compile",
                                "(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;"
                                        + "Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V"))
                .mixin("TacZPartPoseMixin", geomProp, p ->
                        p.hasClass(funcPart)
                                && p.hasField(arCompat, "LOADED", "Z")
                                && p.hasMethod(arCompat, "shouldAccelerate", "()Z")
                                && p.hasMethod(arCompat, "isAccelerated", "(Lcom/mojang/blaze3d/vertex/VertexConsumer;)Z")
                                && p.hasMethod(part, "translateAndRotateAndScale",
                                "(Lcom/mojang/blaze3d/vertex/PoseStack;)V")
                                && p.hasMethod(part, "compile",
                                "(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;"
                                        + "Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V")
                                && p.hasAnyMethod(part, "render", TACZ_PART_RENDER_9, TACZ_PART_RENDER_10)
                                && p.hasAnyMethod(funcPart, "render", TACZ_PART_RENDER_9, TACZ_PART_RENDER_10))
                .mixin("TacZAnimationEndpointsMixin", List.of(geomProp, "stannum.taczFastEndpoints"), p ->
                        p.hasField(interpolator, "content",
                                "Lcom/tacz/guns/api/client/animation/AnimationChannelContent;")
                                && p.hasMethod(interpolator, "getValue", "(IZ)[F")
                                && p.hasMethod(interpolator, "getAsQuaternion", "(IZ)[F")
                                && p.hasMethod(interpolator, "getAsThreeAxis", null)
                                && p.hasMethod(interpolator, "doSphericalLinear", null)
                                && p.hasMethod(interpolator, "doSphericalSquad", null))
                .mixin("TacZFirstPersonBufferMixin", geomProp, p ->
                        p.hasMethod(wrapper, "renderFirstPerson",
                                "(Lnet/minecraft/client/player/LocalPlayer;Lnet/minecraft/world/item/ItemStack;"
                                        + "Lnet/minecraft/world/item/ItemDisplayContext;"
                                        + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                                        + "Lnet/minecraft/client/renderer/MultiBufferSource;IF)V"))
                .mixin("TacZGunDataAccessorMixin", cacheProp, p ->
                        p.hasClass(gunItem) && p.hasClass(gunAccessor)
                                && p.hasMethod(gunAccessor, "getGunId",
                                "(Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/resources/ResourceLocation;"))
                .mixin("TacZAttachmentDataAccessorMixin", cacheProp, p ->
                        p.hasClass(attItem) && p.hasClass(attAccessor)
                                && p.hasMethod(attAccessor, "getAttachmentId",
                                "(Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/resources/ResourceLocation;"))
                .group(List.of("TacZGunModelRenderMixin", "TacZStencilHelperMixin"), cacheProp, p ->
                        p.hasField(arCompat, "LOADED", "Z")
                                && p.hasMethod(arCompat, "shouldAccelerate", "()Z")
                                && p.hasField(gunModel, "currentAttachmentItem", "Ljava/util/EnumMap;")
                                && p.hasField(gunModel, "adapterToRender", "Ljava/util/Set;")
                                && p.hasField(gunModel, "currentGunItem", "Lnet/minecraft/world/item/ItemStack;")
                                && p.hasField(gunModel, "currentExtendMagLevel", "I")
                                && (p.methodCalls(gunModel, "render", TACZ_GUN_RENDER_11,
                                "com/tacz/guns/api/item/attachment/AttachmentType",
                                "values", "()[Lcom/tacz/guns/api/item/attachment/AttachmentType;")
                                || p.methodCalls(gunModel, "render", TACZ_GUN_RENDER_6,
                                "com/tacz/guns/api/item/attachment/AttachmentType",
                                "values", "()[Lcom/tacz/guns/api/item/attachment/AttachmentType;"))
                                && p.hasMethod(renderHelper, "enableItemEntityStencilTest", "()V")
                                && p.hasMethod(renderHelper, "disableItemEntityStencilTest", "()V"))
                .mixin("TacZDisplayAccess", cacheProp, p ->
                        p.hasField(display, "sounds", "Ljava/util/Map;"))
                .mixin("TacZHotbarPrewarmMixin", List.of(cacheProp, "stannum.taczHotbarPrewarm"), p ->
                        p.hasMethod(tickAnim, "tickAnimation",
                                "(Lnet/minecraftforge/event/TickEvent$ClientTickEvent;)V"))
                .group(List.of("TacZSoundAssetsMixin", "TacZPlaybackMixin"),
                        List.of(reloadProp, "stannum.taczLazyAudio"), p ->
                        p.hasClass("com.tacz.guns.client.resource.manager.SoundAssetsManager$SoundData")
                                && p.hasField(soundMgr, "filetoidconverter",
                                "Lnet/minecraft/resources/FileToIdConverter;")
                                && p.hasMethod(soundMgr, "m_5944_",
                                "(Lnet/minecraft/server/packs/resources/ResourceManager;"
                                        + "Lnet/minecraft/util/profiling/ProfilerFiller;)Ljava/lang/Object;")
                                && p.hasMethod(soundMgr, "m_5787_",
                                "(Ljava/lang/Object;Lnet/minecraft/server/packs/resources/ResourceManager;"
                                        + "Lnet/minecraft/util/profiling/ProfilerFiller;)V")
                                && p.hasMethod(soundMgr, "getData",
                                "(Lnet/minecraft/resources/ResourceLocation;)"
                                        + "Lcom/tacz/guns/client/resource/manager/SoundAssetsManager$SoundData;")
                                && p.hasMethod(playEvent, "onPlaySoundSource",
                                "(Lnet/minecraftforge/client/event/sound/PlaySoundSourceEvent;)V")
                                && p.hasMethod("com.mojang.blaze3d.audio.Channel", "m_83656_",
                                "(Lcom/mojang/blaze3d/audio/SoundBuffer;)V"))
                .mixin("TacZModelReloadMixin", List.of(reloadProp, "stannum.taczStreamModels"), p ->
                        p.hasClass(taczAnchor)
                                && p.hasClass("com.tacz.guns.client.resource.pojo.model.BedrockModelPOJO")
                                && p.hasClass("com.tacz.guns.client.resource.pojo.animation.bedrock.BedrockAnimationFile")
                                && p.hasField(jsonMgr, "dataClass", "Ljava/lang/Class;")
                                && p.hasField(jsonMgr, "gson", "Lcom/google/gson/Gson;")
                                && p.hasField(jsonMgr, "fileToIdConverter",
                                "Lnet/minecraft/resources/FileToIdConverter;")
                                && p.hasField(jsonMgr, "dataMap", "Ljava/util/Map;")
                                && p.hasMethod(jsonMgr, "parseJson", "(Lcom/google/gson/JsonElement;)Ljava/lang/Object;")
                                && p.hasMethod(jsonMgr, "m_5944_",
                                "(Lnet/minecraft/server/packs/resources/ResourceManager;"
                                        + "Lnet/minecraft/util/profiling/ProfilerFiller;)Ljava/lang/Object;")
                                && p.hasMethod(jsonMgr, "m_5787_",
                                "(Ljava/lang/Object;Lnet/minecraft/server/packs/resources/ResourceManager;"
                                        + "Lnet/minecraft/util/profiling/ProfilerFiller;)V"))
                .build();
    }

    static MixinModule arcana() {
        return MixinModule.forMod("taczexpands", "taczexpands", "TaCZ: Arcana", "taczexpands")
                .anchors(ArcanaResourcePatcher.TARGET, ArcanaGunLookupPatcher.GUN_DATA,
                        ArcanaGunLookupPatcher.ATTACHMENTS, ArcanaGunLookupPatcher.GUN_SKILLS)
                .mixin("ArcanaResourceBudgetMixin", "stannum.arcanaResourceBudget", ArcanaResourcePatcher::matches)
                .serverGroup(List.of("ArcanaGunIdCacheMixin"), "stannum.taczIdCache", ArcanaGunLookupPatcher::matchesGunId)
                .serverGroup(List.of("ArcanaAttachmentLookupMixin"), "stannum.arcanaAttachmentLookup",
                        ArcanaGunLookupPatcher::matchesAttachments)
                .serverGroup(List.of("ArcanaGunSkillLookupMixin"), "stannum.arcanaAttachmentLookup",
                        ArcanaGunLookupPatcher::matchesGunSkills)
                .mixin("ArcanaCameraSelectionMixin", ArcanaCameraSelectionPatcher.PROPERTY,
                        ArcanaCameraSelectionPatcher::matches)
                .build();
    }

    static MixinModule rulebreaker() {
        String hexagram = "com.yongye.tacztest.client.HexagramRenderer";
        String method = "onRenderLevelStage";
        String descriptor = "(Lnet/minecraftforge/client/event/RenderLevelStageEvent;)V";
        return MixinModule.forMod("tacztest", "tacztest", "TaCZ: Rulebreaker", "tacztest")
                .anchors(RulebreakerInventoryPatcher.TARGET, RulebreakerFieldCensusPatcher.TARGET)
                .serverGroup(List.of("RulebreakerImmortalInventoryMixin"), "stannum.rulebreakerInventory",
                        RulebreakerInventoryPatcher::matches)
                .serverGroup(List.of("RulebreakerFieldCensusMixin"), "stannum.rulebreakerFieldCensus",
                        RulebreakerFieldCensusPatcher::matches)
                .mixin("RulebreakerStarsLookupMixin", "stannum.rulebreakerEntityLookup",
                        RulebreakerEntityLookupPatcher::matchesMirror)
                .mixin("RulebreakerBossLookupMixin", "stannum.rulebreakerEntityLookup",
                        RulebreakerEntityLookupPatcher::matchesBoss)
                .mixin("RulebreakerHexagramMixin", "stannum.rulebreakerHexagram", probe ->
                        probe.hasField(hexagram, "holders", "Ljava/util/Set;")
                                && probe.methodReadsStaticField(hexagram, method, descriptor, hexagram, "holders",
                                        "Ljava/util/Set;")
                                && probe.methodCallsOnce(hexagram, method, descriptor,
                                        "net/minecraft/client/multiplayer/ClientLevel", "m_104735_", "()Ljava/lang/Iterable;")
                                && probe.methodCallsOnce(hexagram, method, descriptor,
                                        "java/lang/Iterable", "iterator", "()Ljava/util/Iterator;"))
                .build();
    }

    static MixinModule lrtactical() {
        String combatProv = "me.xjqsh.lrtactical.capability.CombatPropertiesProvider";
        String cooldownProv = "me.xjqsh.lrtactical.capability.CustomItemCoolDownsProvider";
        String getCap2 = "(Lnet/minecraftforge/common/capabilities/Capability;"
                + "Lnet/minecraft/core/Direction;)Lnet/minecraftforge/common/util/LazyOptional;";
        String capDesc = "Lnet/minecraftforge/common/capabilities/Capability;";

        return MixinModule.forMod("lrtactical", "lrtactical", "LesRaisins Tactical Equipments", "lrtactical")
                .aliasProperty("stannum.module.mod_compat")
                .anchors("me.xjqsh.lrtactical.EquipmentMod", combatProv)
                .mixin("LRTacticalCapProvidersMixin", "stannum.lrtacticalFastCapabilities", p ->
                        p.hasField(combatProv, "CAPABILITY", capDesc)
                                && p.hasField(combatProv, "instance",
                                "Lme/xjqsh/lrtactical/capability/CombatProperties;")
                                && p.hasMethod(combatProv, "getCapability", getCap2)
                                && p.hasField(cooldownProv, "CAPABILITY", capDesc)
                                && p.hasField(cooldownProv, "instance",
                                "Lme/xjqsh/lrtactical/capability/CustomItemCoolDowns;")
                                && p.hasMethod(cooldownProv, "getCapability", getCap2))
                .build();
    }
}
