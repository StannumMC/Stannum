package io.github.stannummc.stannum.engine;

import io.github.stannummc.stannum.compat.superbwarfare.SbwCannonHooks;

import java.util.List;
import java.util.function.Predicate;

final class VehicleMixinModules {
    private VehicleMixinModules() {}

    static MixinModule superbWarfare() {
        String obb = "com.atsuishio.superbwarfare.tools.OBB";
        String obbCompanion = "com.atsuishio.superbwarfare.tools.OBB$Companion";
        String obbEntity = "com.atsuishio.superbwarfare.entity.OBBEntity";
        String smokeDecoy = "com.atsuishio.superbwarfare.entity.projectile.SmokeDecoyEntity";
        String seekTool = "com.atsuishio.superbwarfare.tools.SeekTool";
        String traceTool = "com.atsuishio.superbwarfare.tools.TraceTool";
        String overlayTrace = "com.atsuishio.superbwarfare.client.overlay.OverlayTraceHandler";
        String vehicleEntity = "com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity";
        String vehicleConfig = "com.atsuishio.superbwarfare.config.server.VehicleConfig";
        String clientEventHandler = "com.atsuishio.superbwarfare.event.ClientEventHandler";
        String entityTypesTag = "com.atsuishio.superbwarfare.init.ModTags$EntityTypes";
        String gunData = "com.atsuishio.superbwarfare.data.gun.GunData";
        String gunDataCompanion = "com.atsuishio.superbwarfare.data.gun.GunData$Companion";
        String gunProp = "com.atsuishio.superbwarfare.data.gun.GunProp";
        String gunRes = "com.atsuishio.superbwarfare.resource.gun.GunResource";
        String customGunRenderer = "com.atsuishio.superbwarfare.client.renderer.CustomGunRenderer";
        String geoVehicleRenderer = "com.atsuishio.superbwarfare.client.renderer.entity.GeoVehicleRenderer";
        String lightRegistry = "com.atsuishio.superbwarfare.client.lighting.LightPositionRegistry";

        String entityIndexProperty = "stannum.sbwEntityIndex";
        Predicate<BytecodeProbe> supportsEntityIndex = p -> p.hasClass(obbEntity)
                && p.hasClass(smokeDecoy)
                && p.hasClass(obb)
                && p.hasMethod("net.minecraft.world.entity.Entity", "onAddedToWorld", "()V")
                && p.hasMethod("net.minecraft.world.entity.Entity", "onRemovedFromWorld", "()V")
                && (p.hasClass("com.atsuishio.superbwarfare.mixins.LevelMixin")
                || p.hasClass("com.atsuishio.superbwarfare.mixins.ProjectileUtilMixin"));

        return MixinModule.forMod("superbwarfare", "superbwarfare", "Superb Warfare", "superbwarfare")
                .anchors(obb, gunData, obbEntity)
                .group(List.of("SuperbWarfareEntityTrackerMixin", "SuperbWarfareObbWorldQueryMixin"),
                        entityIndexProperty, supportsEntityIndex)
                .mixin("SuperbWarfareObbMixin", "stannum.sbwFastObb", p ->
                        p.hasField(obb, "center", "Lorg/joml/Vector3d;")
                                && p.hasField(obb, "extents", "Lorg/joml/Vector3d;")
                                && p.hasField(obb, "rotation", "Lorg/joml/Quaterniond;")
                                && p.hasMethod(obb, "contains", "(Lnet/minecraft/world/phys/Vec3;)Z")
                                && p.hasMethod(obb, "getEmbeddingFace", "(Lnet/minecraft/world/phys/Vec3;)I")
                                && p.hasMethod(obb, "getEmbeddingDepth", "(Lnet/minecraft/world/phys/Vec3;)D")
                                && p.hasMethod(obb, "clip",
                                "(Lorg/joml/Vector3d;Lorg/joml/Vector3d;)Ljava/util/Optional;")
                                && p.hasMethod(obb, "isColliding",
                                "(Lcom/atsuishio/superbwarfare/tools/OBB;Lnet/minecraft/world/phys/AABB;)Z"))
                .mixin("SuperbWarfareObbCompanionMixin", "stannum.sbwFastObb", p ->
                        p.hasMethod(obbCompanion, "isColliding",
                                "(Lcom/atsuishio/superbwarfare/tools/OBB;Lnet/minecraft/world/phys/AABB;)Z")
                                && p.hasMethod(obbCompanion, "rayIntersect",
                                "(Lcom/atsuishio/superbwarfare/tools/OBB;"
                                        + "Lnet/minecraft/world/phys/Vec3;"
                                        + "Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;"))
                .mixin("SuperbWarfareSeekToolMixin", entityIndexProperty, p ->
                        supportsEntityIndex.test(p)
                                && p.hasField(seekTool, "NOT_IN_SMOKE", "Ljava/util/function/Predicate;")
                                && p.hasField(seekTool, "NOT_IN_SMOKE_WITH_RANGE", "Ljava/util/function/BiPredicate;")
                                && p.hasMethod(seekTool, "<clinit>", "()V"))
                .mixin("SuperbWarfareOverlayTraceMixin",
                        List.of(entityIndexProperty, "stannum.sbwFastOverlayTrace"), p ->
                        supportsEntityIndex.test(p)
                                && p.hasField(overlayTrace, "playerReachEntity", "Lnet/minecraft/world/entity/Entity;")
                                && p.hasField(overlayTrace, "maxRangeEntity", "Lnet/minecraft/world/entity/Entity;")
                                && p.hasField(overlayTrace, "cameraEntity", "Lnet/minecraft/world/entity/Entity;")
                                && p.hasField(overlayTrace, "blockMaxRangeResult",
                                "Lnet/minecraft/world/phys/BlockHitResult;")
                                && p.hasField(vehicleConfig, "VEHICLE_INFO_DISPLAY_DISTANCE",
                                "Lnet/minecraftforge/common/ForgeConfigSpec$IntValue;")
                                && p.hasField(seekTool, "BASIC_FILTER", "Ljava/util/function/Predicate;")
                                && p.hasField(seekTool, "NOT_IN_SMOKE", "Ljava/util/function/Predicate;")
                                && p.hasField(entityTypesTag, "DECOY", "Lnet/minecraft/tags/TagKey;")
                                && p.hasMethod(vehicleEntity, "getSeatIndex", "(Lnet/minecraft/world/entity/Entity;)I")
                                && p.hasMethod(vehicleEntity, "hasWeapon", "(I)Z")
                                && p.hasMethod(vehicleEntity, "getShootDirectionForHud",
                                "(Lnet/minecraft/world/entity/Entity;F)Lnet/minecraft/world/phys/Vec3;")
                                && p.hasMethod(vehicleEntity, "getShootPosForHud",
                                "(Lnet/minecraft/world/entity/Entity;F)Lnet/minecraft/world/phys/Vec3;")
                                && p.hasMethod(overlayTrace, "handlePlayerTrace",
                                "(Lnet/minecraft/world/entity/player/Player;)V")
                                && p.hasMethod(overlayTrace, "handleCameraTrace",
                                "(Lnet/minecraft/world/entity/player/Player;)V")
                                && p.hasMethod(traceTool, "findLookingEntity",
                                "(Lnet/minecraft/world/entity/Entity;D)Lnet/minecraft/world/entity/Entity;")
                                && p.hasMethod(traceTool, "cameraFindLookingEntity",
                                "(Lnet/minecraft/world/entity/player/Player;"
                                        + "Lnet/minecraft/world/phys/Vec3;"
                                        + "Lnet/minecraft/world/phys/Vec3;D)Lnet/minecraft/world/entity/Entity;")
                                && p.hasMethod(traceTool, "findLookDecoy",
                                "(Lnet/minecraft/world/entity/player/Player;"
                                        + "Lnet/minecraft/world/phys/Vec3;"
                                        + "Lnet/minecraft/world/phys/Vec3;D)Lnet/minecraft/world/entity/Entity;"))
                .mixin("SuperbWarfareGunDataMixin", "stannum.sbwGunWrapperMru", p ->
                        p.hasField(gunData, "stack", "Lnet/minecraft/world/item/ItemStack;")
                                && p.hasMethod(gunData, "from",
                                "(Lnet/minecraft/world/item/ItemStack;)"
                                        + "Lcom/atsuishio/superbwarfare/data/gun/GunData;"))
                .mixin("SuperbWarfareGunDataCompanionMixin", "stannum.sbwGunWrapperMru", p ->
                        p.hasField(gunData, "stack", "Lnet/minecraft/world/item/ItemStack;")
                                && p.hasMethod(gunDataCompanion, "from",
                                "(Lnet/minecraft/world/item/ItemStack;Lkotlin/jvm/functions/Function0;)"
                                        + "Lcom/atsuishio/superbwarfare/data/gun/GunData;"))
                .mixin("SuperbWarfareGunResourceMixin", "stannum.sbwGunWrapperMru", p ->
                        p.hasField(gunRes, "stack", "Lnet/minecraft/world/item/ItemStack;")
                                && p.hasMethod(gunRes, "from",
                                "(Lnet/minecraft/world/item/ItemStack;)"
                                        + "Lcom/atsuishio/superbwarfare/resource/gun/GunResource;"))
                .mixin("SuperbWarfareCustomGunRendererMixin", "stannum.sbwIlluminatedSubtree", p ->
                        p.hasClass("software.bernie.geckolib.cache.object.BakedGeoModel")
                                && p.hasMethod(customGunRenderer, "renderIlluminatedBones",
                                "(Lsoftware/bernie/geckolib/cache.object/BakedGeoModel;"
                                        .replace("cache.object", "cache/object")
                                        + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                                        + "Lnet/minecraft/client/renderer/MultiBufferSource;"
                                        + "Lcom/atsuishio/superbwarfare/item/gun/GunGeoItem;"
                                        + "Lnet/minecraft/client/renderer/RenderType;"
                                        + "Lcom/mojang/blaze3d/vertex/VertexConsumer;FIIFFFF)V")
                                && p.hasMethod(customGunRenderer, "illuminatedRender",
                                "(Lcom/mojang/blaze3d/vertex/PoseStack;"
                                        + "Lcom/atsuishio/superbwarfare/item/gun/GunGeoItem;"
                                        + "Lsoftware/bernie/geckolib/cache/object/GeoBone;"
                                        + "Lnet/minecraft/client/renderer/RenderType;"
                                        + "Lnet/minecraft/client/renderer/MultiBufferSource;"
                                        + "Lcom/mojang/blaze3d/vertex/VertexConsumer;FIIFFFF)V"))
                .mixin("SuperbWarfareGeoVehicleRendererMixin", "stannum.sbwDummyProjectilePool", p ->
                        p.hasField(geoVehicleRenderer, "seatsCache", "Ljava/util/List;")
                                && p.hasMethod(geoVehicleRenderer, "renderCustomPart",
                                "(Lcom/atsuishio/superbwarfare/entity/vehicle/base/VehicleEntity;"
                                        + "Lcom/atsuishio/superbwarfare/client/model/entity/VehicleModelInstance;"
                                        + "Lcom/mojang/blaze3d/vertex/PoseStack;FF"
                                        + "Lnet/minecraft/client/renderer/MultiBufferSource;I)V")
                                && p.hasField(gunProp, "PROJECTILE_DUMMY_INFO",
                                "Lcom/atsuishio/superbwarfare/data/gun/GunProp;")
                                && p.hasField(gunProp, "SHOOT_POS",
                                "Lcom/atsuishio/superbwarfare/data/gun/GunProp;")
                                && p.hasField(gunProp, "PROJECTILE",
                                "Lcom/atsuishio/superbwarfare/data/gun/GunProp;")
                                && p.hasField(clientEventHandler, "zoomVehicle", "Z")
                                && p.hasMethod("com.atsuishio.superbwarfare.data.gun.ShootPos",
                                "getPositions", "()Ljava/util/ArrayList;")
                                && p.hasMethod("com.atsuishio.superbwarfare.data.gun.ProjectileInfo",
                                "getItemId", "()Ljava/lang/String;")
                                && p.hasMethod("com.atsuishio.superbwarfare.data.gun.ProjectileDummyInfo",
                                "getHideDummyWhileZooming", "()Z")
                                && p.hasClass("com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BoneState"))
                .mixin("SuperbWarfareLightRegistryMixin", "stannum.sbwSafeLightRegistry", p ->
                        p.hasField(lightRegistry, "sparks", "Lit/unimi/dsi/fastutil/longs/Long2LongOpenHashMap;")
                                && p.hasField(lightRegistry, "active", "Lit/unimi/dsi/fastutil/longs/LongOpenHashSet;")
                                && p.hasField(lightRegistry, "expiredBuf", "Lit/unimi/dsi/fastutil/longs/LongArrayList;")
                                && p.hasField(lightRegistry, "currentTick", "J")
                                && p.hasMethod(lightRegistry, "getLevel", "(J)I")
                                && p.hasMethod(lightRegistry, "isEmpty", "()Z")
                                && p.hasMethod(lightRegistry, "putSpark", "(JIII)V")
                                && p.hasMethod(lightRegistry, "removeSpark", "(J)V")
                                && p.hasMethod(lightRegistry, "tick", "()V")
                                && p.hasMethod(lightRegistry, "clear", "()V"))
                .serverGroup(List.of("SuperbWarfareCannonShellChunkMixin", "SuperbWarfareCannonTicketMixin"),
                        "stannum.sbwCannonChunkBudget", SbwCannonHooks::isCompatible)
                .mixin("SuperbWarfareVehicleDataCacheMixin", "stannum.sbwVehicleDataCache", p -> {
                    String sbwVehicleData = "com.atsuishio.superbwarfare.data.vehicle.VehicleData";
                    String sbwDefaultVehicleData = "com.atsuishio.superbwarfare.data.vehicle.DefaultVehicleData";
                    return p.hasField(sbwVehicleData, "vehicle", "Lcom/atsuishio/superbwarfare/entity/vehicle/base/VehicleEntity;")
                            && p.hasField(sbwVehicleData, "cache", "Lcom/atsuishio/superbwarfare/data/vehicle/DefaultVehicleData;")
                            && p.hasField(sbwDefaultVehicleData, "isDefaultData", "Z")
                            && p.hasMethod(sbwVehicleData, "getRegistryId", "(Lnet/minecraft/world/entity/EntityType;)Ljava/lang/String;")
                            && p.hasMethod(sbwVehicleData, "getDefault", "(Ljava/lang/String;)Lcom/atsuishio/superbwarfare/data/vehicle/DefaultVehicleData;")
                            && p.hasMethod(sbwVehicleData, "compute", "(Lcom/atsuishio/superbwarfare/entity/vehicle/base/VehicleEntity;)Lcom/atsuishio/superbwarfare/data/vehicle/DefaultVehicleData;")
                            && p.hasMethod(sbwVehicleData, "compute", "()Lcom/atsuishio/superbwarfare/data/vehicle/DefaultVehicleData;")
                            && p.hasField(vehicleEntity, "OVERRIDE", "Lnet/minecraft/network/syncher/EntityDataAccessor;")
                            && p.hasMethod(vehicleEntity, "isInitialized", "()Z")
                            && p.hasField("com.atsuishio.superbwarfare.data.CustomData", "VEHICLE_DATA", null);
                })
                .build();
    }

    static MixinModule simpleBedrockModel() {
        String v1Bone = "com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockBone";
        String v1Cube = "com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockCube";
        String v1Accel = "com.github.mcmodderanchor.simplebedrockmodel.v1.client.compat.acceleratedrendering.AcceleratedRenderingCompat";
        String v2State = "com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BoneState";
        String v2Tree = "com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BoneTreeInstance";
        String v2Baked = "com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.baked.BakedBedrockModel";
        String v2TreeModel = "com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.tree.TreeBedrockModel";

        String v1AccelDesc = "(Lcom/github/mcmodderanchor/simplebedrockmodel/v1/common/model/BedrockBone;"
                + "Lcom/mojang/blaze3d/vertex/PoseStack$Pose;"
                + "Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)Z";
        Predicate<BytecodeProbe> v1ModernBone = p ->
                p.hasMethod(v1Accel, "renderCubes", v1AccelDesc)
                        && p.hasMethod(v1Accel, "renderMeshes", v1AccelDesc)
                        && p.hasField(v1Bone, "cubes", "Lit/unimi/dsi/fastutil/objects/ObjectList;")
                        && p.hasField(v1Bone, "meshes", "Lit/unimi/dsi/fastutil/objects/ObjectList;")
                        && p.hasField(v1Bone, "children", "Lit/unimi/dsi/fastutil/objects/ObjectList;")
                        && p.hasField(v1Bone, "rotation", "Lorg/joml/Quaternionf;")
                        && p.hasField(v1Bone, "xScale", "F")
                        && p.hasField(v1Bone, "yScale", "F")
                        && p.hasField(v1Bone, "zScale", "F")
                        && p.hasMethod(v1Bone, "hasGeometryInTree", "(Z)Z")
                        && p.hasMethod(v1Bone, "isScaleTooSmallToRender", "()Z")
                        && p.hasMethod(v1Bone, "translateAndRotateAndScale",
                        "(Lcom/mojang/blaze3d/vertex/PoseStack;)V")
                        && p.hasMethod(v1Bone, "renderGeometryPass",
                        "(Lcom/mojang/blaze3d/vertex/PoseStack;"
                                + "Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFFZ)V")
                        && p.hasMethod(v1Bone, "compile",
                        "(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;"
                                + "Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V")
                        && p.hasMethod(v1Bone, "compileMeshes",
                        "(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;"
                                + "Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V");

        return MixinModule.forMod("simplebedrockmodel", "simplebedrockmodel",
                        "Simple Bedrock Model", "simplebedrockmodel")
                .anchors(v1Bone, v2State, v2Baked)
                .mixin("SbmV1BedrockBoneMixin", v1ModernBone)
                .mixin("SbmV1LegacyBedrockBoneMixin", p ->
                        !v1ModernBone.test(p)
                                && p.hasField(v1Bone, "cubes", "Lit/unimi/dsi/fastutil/objects/ObjectList;")
                                && p.hasField(v1Bone, "children", "Lit/unimi/dsi/fastutil/objects/ObjectList;")
                                && p.hasField(v1Bone, "x", "F")
                                && p.hasField(v1Bone, "y", "F")
                                && p.hasField(v1Bone, "z", "F")
                                && p.hasField(v1Bone, "rotation", "Lorg/joml/Quaternionf;")
                                && p.hasField(v1Bone, "xScale", "F")
                                && p.hasField(v1Bone, "yScale", "F")
                                && p.hasField(v1Bone, "zScale", "F")
                                && p.hasField(v1Bone, "visible", "Z")
                                && p.hasField(v1Bone, "illuminated", "Z")
                                && p.hasMethod(v1Bone, "translateAndRotateAndScale",
                                "(Lcom/mojang/blaze3d/vertex/PoseStack;)V")
                                && p.hasMethod(v1Bone, "render",
                                "(Lcom/mojang/blaze3d/vertex/PoseStack;"
                                        + "Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V")
                                && p.hasMethod(v1Bone, "compile",
                                "(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;"
                                        + "Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V")
                                && p.hasMethod(v1Cube, "compile",
                                "(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;[Lorg/joml/Vector3f;"
                                        + "Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V"))
                .mixin("SbmV2BoneStateMixin", p ->
                        p.hasField(v2State, "definition",
                                "Lcom/github/mcmodderanchor/simplebedrockmodel/v2/common/model/runtime/BoneDefinition;")
                                && p.hasField(v2State, "rotation", "Lorg/joml/Quaternionf;")
                                && p.hasField(v2State, "xScale", "F")
                                && p.hasField(v2State, "yScale", "F")
                                && p.hasField(v2State, "zScale", "F")
                                && p.hasMethod(v2State, "applyCurrentSelfTransform",
                                "(Lorg/joml/Matrix4f;)Lorg/joml/Matrix4f;")
                                && p.hasMethod(v2State, "applyCurrentSelfTransform",
                                "(Lorg/joml/Matrix4f;Lorg/joml/Matrix3f;)V"))
                .mixin("SbmV2BoneTreeMixin", p ->
                        p.hasClass("com.maydaymemory.mae.basic.Pose")
                                && p.hasField(v2Tree, "bones",
                                "[Lcom/github/mcmodderanchor/simplebedrockmodel/v2/common/model/runtime/BoneState;")
                                && p.hasMethod(v2Tree, "getGlobalTransform", "(I)Lorg/joml/Matrix4f;")
                                && p.hasMethod(v2Tree, "applyPose", "(Lcom/maydaymemory/mae/basic/Pose;)V"))
                .mixin("SbmV2PosePoolMixin", p ->
                        p.hasMethod("com.mojang.blaze3d.vertex.PoseStack", "m_85836_", "()V")
                                && p.hasMethod("com.mojang.blaze3d.vertex.PoseStack", "m_85849_", "()V")
                                && p.hasMethod(v2Baked, "renderBone",
                                "(Lcom/github/mcmodderanchor/simplebedrockmodel/v2/common/model/runtime/BakedModelInstance;"
                                        + "ILcom/mojang/blaze3d/vertex/PoseStack;"
                                        + "Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFFZZ)V")
                                && p.hasMethod(v2TreeModel, "renderBone",
                                "(Lcom/github/mcmodderanchor/simplebedrockmodel/v2/common/model/runtime/TreeModelInstance;"
                                        + "ILcom/mojang/blaze3d/vertex/PoseStack;"
                                        + "Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFFZZ)V"))
                .build();
    }
}
