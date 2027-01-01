package io.github.stannummc.stannum.engine;

import io.github.stannummc.stannum.compat.CagedMobsShadowCompat;
import io.github.stannummc.stannum.compat.CitadelPathfindingCompat;
import io.github.stannummc.stannum.compat.FluidRenderTypeEventBytecodePatcher;
import io.github.stannummc.stannum.engine.render.ModelPoseResetPatcher;
import io.github.stannummc.stannum.engine.worldgen.FastNoiseColumnPatcher;
import org.objectweb.asm.Opcodes;

import java.util.List;
import java.util.function.Predicate;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.variable;

final class CreatureMixinModules {
    private CreatureMixinModules() {}

    static MixinModule citadel() {
        String proxy = "com.github.alexthe666.citadel.ClientProxy";
        String modelBox = "com.github.alexthe666.citadel.client.model.TabulaModelRenderUtils$ModelBox";
        String advBox = "com.github.alexthe666.citadel.client.model.AdvancedModelBox";
        String tabula = "com.github.alexthe666.citadel.client.model.TabulaModel";

        return MixinModule.forMod("citadel", "citadel", "Citadel", "citadel")
                .anchors(proxy, advBox, tabula)
                .patch("CitadelServerCacheMixin", "stannum.citadelReleaseServer",
                        ServerCachePatcher.CITADEL::matches, ServerCachePatcher.CITADEL::patch)
                .mixin("CitadelWorldOpenMixin", p ->
                        p.methodCalls(proxy, "onOpenGui",
                                "(Lnet/minecraftforge/client/event/ScreenEvent$Opening;)V",
                                "it/unimi/dsi/fastutil/booleans/BooleanConsumer", "accept", "(Z)V"))
                .group(List.of("CitadelModelBoxMixin", "CitadelAdvancedModelBoxMixin"),
                        "stannum.citadelFastBoxes", p ->
                        p.hasClass("net.caffeinemc.mods.sodium.api.vertex.format.common.ModelVertex")
                                && hasPackedBoxConstructor(p, modelBox)
                                && p.hasField(advBox, "scaleX", "F")
                                && p.hasField(advBox, "scaleY", "F")
                                && p.hasField(advBox, "scaleZ", "F")
                                && p.hasField(advBox, "scaleChildren", "Z")
                                && p.hasField(advBox, "cubeList", "Lit/unimi/dsi/fastutil/objects/ObjectList;")
                                && p.hasField(advBox, "childModels", "Lit/unimi/dsi/fastutil/objects/ObjectList;")
                                && p.hasMethod(advBox, "translateAndRotate",
                                "(Lcom/mojang/blaze3d/vertex/PoseStack;)V")
                                && p.hasMethod(advBox, "doRender",
                                "(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;"
                                        + "Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V")
                                && p.hasMethod(advBox, "render",
                                "(Lcom/mojang/blaze3d/vertex/PoseStack;"
                                        + "Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V"))
                .mixin("CitadelTabulaModelMixin", "stannum.citadelFastTabulaLookup", p ->
                        p.hasField(tabula, "cubes", "Ljava/util/Map;")
                                && p.hasField(tabula, "identifierMap", "Ljava/util/Map;")
                                && p.hasField(tabula, "rootBoxes", "Ljava/util/List;")
                                && p.hasMethod(tabula, "<init>",
                                "(Lcom/github/alexthe666/citadel/client/model/container/TabulaModelContainer;"
                                        + "Lcom/github/alexthe666/citadel/client/model/ITabulaModelAnimator;)V")
                                && p.hasMethod(tabula, "parts", "()Ljava/lang/Iterable;"))
                .mixin("CitadelPathJobAllocMixin", "stannum.citadelFastPathfinding",
                        CitadelPathfindingCompat::isCompatible)
                .mixin("CitadelFluidRenderTypeHookMixin", FluidRenderTypeEventBytecodePatcher.PROPERTY,
                        FluidRenderTypeEventBytecodePatcher::isCitadelCompatible)
                .build();
    }

    static MixinModule iceAndFire() {
        String layeredTex = "com.github.alexthe666.iceandfire.client.texture.ArrayLayeredTexture";
        String animLib = "com.github.alexthe666.iceandfire.client.model.util.DragonAnimationsLibrary";
        String pathJob = "com.github.alexthe666.iceandfire.pathfinding.raycoms.pathjobs.AbstractPathJob";
        String blockPos = "net/minecraft/core/BlockPos";
        String direction = "net/minecraft/core/Direction";
        String facing = "(L" + blockPos + ";L" + blockPos + ";)L" + direction + ";";
        return MixinModule.forMod("iceandfire", "iceandfire", "Ice and Fire", "iceandfire")
                .anchors(layeredTex, animLib, pathJob)
                .mixin("IceAndFirePathJobDirectionMixin", "stannum.iceAndFirePathDirection", p ->
                        p.resolveMethod(pathJob, "getXZFacing", facing, method -> {
                            var body = BytecodeInstructions.of(method);
                            return (method.access & Opcodes.ACC_STATIC) != 0
                                    && body.code().length == 13 && body.matches(0, List.of(
                                    variable(Opcodes.ALOAD, 1), variable(Opcodes.ALOAD, 0),
                                    member(Opcodes.INVOKEVIRTUAL, blockPos, "m_121996_",
                                            "(Lnet/minecraft/core/Vec3i;)L" + blockPos + ";"),
                                    variable(Opcodes.ASTORE, 2), variable(Opcodes.ALOAD, 2),
                                    member(Opcodes.INVOKEVIRTUAL, blockPos, "m_123341_", "()I"),
                                    opcode(Opcodes.I2F), opcode(Opcodes.FCONST_0), variable(Opcodes.ALOAD, 2),
                                    member(Opcodes.INVOKEVIRTUAL, blockPos, "m_123343_", "()I"),
                                    opcode(Opcodes.I2F),
                                    member(Opcodes.INVOKESTATIC, direction, "m_122372_", "(FFF)L" + direction + ";"),
                                    opcode(Opcodes.ARETURN)));
                        }) != null)
                .mixin("IceAndFireDragonTextureMixin", "stannum.asyncDragonTextures", p ->
                        p.hasField(layeredTex, "layeredTextureNames", "Ljava/util/List;")
                                && p.hasMethod(layeredTex, "m_6704_",
                                "(Lnet/minecraft/server/packs/resources/ResourceManager;)V"))
                .mixin("IceAndFireDragonModelLookupMixin", "stannum.fastDragonModelLookup", p ->
                        p.hasClass("com.github.alexthe666.citadel.client.model.TabulaModel")
                                && p.hasMethod(animLib, "getModel",
                                "(Lcom/github/alexthe666/iceandfire/client/model/util/IEnumDragonPoses;"
                                        + "Lcom/github/alexthe666/iceandfire/client/model/util/IEnumDragonModelTypes;)"
                                        + "Lcom/github/alexthe666/citadel/client/model/TabulaModel;"))
                .build();
    }

    static MixinModule iafDragonFix() {
        String denPiece = "com.iafdragonfix.structure.DragonDenPiece";

        return MixinModule.forMod("iafdragonfix", "iafdragonfix", "IaF Dragon Fix", "iafdragonfix")
                .aliasProperty("stannum.module.iceandfire")
                .anchors(denPiece)
                .mixin("DragonDenHeightMixin", p ->
                        p.hasMethod(denPiece, "resolveCaveY",
                                "(Lnet/minecraft/world/level/WorldGenLevel;"
                                        + "Lnet/minecraft/world/level/chunk/ChunkGenerator;)I")
                                && p.methodCalls(denPiece, "resolveCenter", null,
                                "com/iafdragonfix/structure/DragonDenPiece",
                                "resolveCaveY",
                                "(Lnet/minecraft/world/level/WorldGenLevel;"
                                        + "Lnet/minecraft/world/level/chunk/ChunkGenerator;)I"))
                .build();
    }

    static MixinModule legendaryMonsters() {
        return MixinModule.forMod("legendary_monsters", "legendarymonsters", "Legendary Monsters", "legendary_monsters")
                .anchors(ModelPoseResetPatcher.LEGENDARY_MONSTERS)
                .mixin("LegendaryMonstersModelPoseResetMixin", ModelPoseResetPatcher.PROPERTY,
                        p -> ModelPoseResetPatcher.matchesAccess(p)
                                && ModelPoseResetPatcher.matches(p, ModelPoseResetPatcher.LEGENDARY_MONSTERS))
                .build();
    }

    static MixinModule alexsCaves() {
        String alexWeb = "com.github.alexmodguy.alexscaves.server.misc.WebHelper";
        String alexVoronoi = "com.github.alexmodguy.alexscaves.server.misc.VoronoiGenerator";
        String alexVoronoiInfo = "Lcom/github/alexmodguy/alexscaves/server/misc/VoronoiGenerator$VoronoiInfo;";
        String alexDistType = "Lcom/github/alexmodguy/alexscaves/server/misc/VoronoiGenerator$DistanceType;";
        String alexRarity = "com.github.alexmodguy.alexscaves.server.level.biome.ACBiomeRarity";

        return MixinModule.forMod("alexscaves", "alexscaves", "Alex's Caves", "alexscaves")
                .aliasProperty("stannum.module.mod_compat")
                .serverGroup(List.of("AbyssalRuinsLocateMixin"), "stannum.abyssalRuinsLocate", AbyssalRuinsLocateCheck::matches)
                .anchors(alexWeb, alexRarity, alexVoronoi)
                .mixin("AlexsCavesCollisionListsMixin", AlexsCavesCollisionListPatcher.PROPERTY,
                        AlexsCavesCollisionListPatcher::matches)
                .mixin("AlexsCavesHologramDepthMixin", "stannum.alexsCavesHologramDepth", p -> {
                    String renderTypes = "com.github.alexmodguy.alexscaves.client.render.ACRenderTypes";
                    String renderTarget = "com.mojang.blaze3d.pipeline.RenderTarget";
                    return p.methodCallsOnce(renderTypes, "lambda$static$2", "()V", Opcodes.INVOKEVIRTUAL,
                            renderTarget, "m_83945_", "(Lcom/mojang/blaze3d/pipeline/RenderTarget;)V")
                            && p.methodReadsStaticField(renderTypes, "lambda$static$2", "()V",
                            "com.github.alexmodguy.alexscaves.client.ClientProxy", "HOLOGRAM_SHADER",
                            "Lnet/minecraft/resources/ResourceLocation;")
                            && p.hasMethod(renderTarget, "isStencilEnabled", "()Z")
                            && p.hasMethod(renderTarget, "enableStencil", "()V");
                })
                .mixin("AlexsCavesMovingBlockBoundsMixin", "stannum.alexsCavesMovingBlockBounds", p -> {
                    String moving = "com.github.alexmodguy.alexscaves.server.entity.item.AbstractMovingBlockEntity";
                    String crushed = "com.github.alexmodguy.alexscaves.server.entity.item.CrushedBlockEntity";
                    String state = "com.github.alexmodguy.alexscaves.server.entity.util.MovingBlockData";
                    return p.hasClass(crushed) && p.hasField(moving, "data", "Ljava/util/List;")
                            && p.hasMethod(state, "getShape", "()Lnet/minecraft/world/phys/shapes/VoxelShape;")
                            && p.hasMethod(state, "getOffset", "()Lnet/minecraft/core/BlockPos;")
                            && p.methodCallsOnce(moving, "m_142242_", "()Lnet/minecraft/world/phys/AABB;",
                            moving, "getShape", "()Lnet/minecraft/world/phys/shapes/VoxelShape;");
                })
                .mixin("CaveCompatibilityTimeoutMixin", p ->
                        p.methodCalls(alexWeb, "getURLContents",
                                "(Ljava/lang/String;Ljava/lang/String;)Ljava/io/BufferedReader;",
                                "java/net/URL", "openConnection", "()Ljava/net/URLConnection;"))
                .group(List.of("AlexsCavesVoronoiMixin", "AlexsCavesBiomeRarityMixin"),
                        "stannum.alexsCavesBiomeCache", p ->
                        p.hasField(alexVoronoi, "RandVecs2D", "[D")
                                && p.hasField(alexVoronoi, "RandVecs3D", "[D")
                                && p.hasField(alexVoronoi, "seed", "J")
                                && p.hasField(alexVoronoi, "offsetAmount", "D")
                                && p.hasField(alexVoronoi, "distanceType", alexDistType)
                                && p.hasMethod(alexVoronoi, "get2", "(DD)" + alexVoronoiInfo)
                                && p.hasMethod(alexVoronoi, "get3", "(DDD)" + alexVoronoiInfo)
                                && p.hasField(alexRarity, "NOISE_X",
                                "Lnet/minecraft/world/level/levelgen/synth/PerlinSimplexNoise;")
                                && p.hasField(alexRarity, "NOISE_Z",
                                "Lnet/minecraft/world/level/levelgen/synth/PerlinSimplexNoise;")
                                && p.hasField(alexRarity, "VORONOI_GENERATOR",
                                "Lcom/github/alexmodguy/alexscaves/server/misc/VoronoiGenerator;")
                                && p.hasField(alexRarity, "biomeSize", "D")
                                && p.hasField(alexRarity, "seperationDistance", "D")
                                && p.hasMethod(alexRarity, "getRareBiomeInfoForQuad",
                                "(JII)" + alexVoronoiInfo))
                .mixin("AlexsCavesMagnetismMixin", "stannum.alexsCavesFastMagnetism", p -> {
                    String magnetUtil = "com.github.alexmodguy.alexscaves.server.entity.util.MagnetUtil";
                    String searchDesc = "(Lnet/minecraft/core/BlockPos;Lnet/minecraft/server/level/ServerLevel;I)"
                            + "Ljava/util/stream/Stream;";
                    String poiManager = "net/minecraft/world/entity/ai/village/poi/PoiManager";
                    String findDesc = "(Ljava/util/function/Predicate;Ljava/util/function/Predicate;"
                            + "Lnet/minecraft/core/BlockPos;ILnet/minecraft/world/entity/ai/village/poi/PoiManager$Occupancy;)"
                            + "Ljava/util/stream/Stream;";
                    return p.hasClass("com.github.alexmodguy.alexscaves.server.entity.util.MagneticEntityAccessor")
                            && p.hasMethod(magnetUtil, "tickMagnetism", "(Lnet/minecraft/world/entity/Entity;)V")
                            && p.hasMethod(magnetUtil, "isPulledByMagnets", "(Lnet/minecraft/world/entity/Entity;)Z")
                            && p.hasMethod(magnetUtil, "attachesToMagnets", "(Lnet/minecraft/world/entity/Entity;)Z")
                            && p.methodCallsOnce(magnetUtil, "getNearbyAttractingMagnets", searchDesc,
                            poiManager, "m_27138_", findDesc)
                            && p.methodCallsOnce(magnetUtil, "getNearbyRepellingMagnets", searchDesc,
                            poiManager, "m_27138_", findDesc)
                            && p.methodOnlyHasInstanceOfs(magnetUtil, "isPulledByMagnets", "(Lnet/minecraft/world/entity/Entity;)Z",
                            List.of(
                                    "net/minecraft/world/entity/item/ItemEntity",
                                    "net/minecraft/world/entity/LivingEntity",
                                    "net/minecraft/world/entity/item/FallingBlockEntity"))
                            && p.hasField("com.github.alexmodguy.alexscaves.server.block.poi.ACPOIRegistry",
                            "ATTRACTING_MAGNETS", "Lnet/minecraftforge/registries/RegistryObject;")
                            && p.hasField("com.github.alexmodguy.alexscaves.server.block.poi.ACPOIRegistry",
                            "REPELLING_MAGNETS", "Lnet/minecraftforge/registries/RegistryObject;");
                })
                .build();
    }

    static MixinModule alexsMobs() {
        String crow = "com.github.alexthe666.alexsmobs.entity.EntityCrow";
        String cropGoal = "com.github.alexthe666.alexsmobs.entity.ai.CrowAICircleCrops";
        String pumpkinGoal = "com.github.alexthe666.alexsmobs.entity.EntityCrow$AIAvoidPumpkins";

        return MixinModule.forMod("alexsmobs", "alexsmobs", "Alex's Mobs", "alexsmobs")
                .aliasProperty("stannum.module.mod_compat")
                .anchors(crow, cropGoal)
                .patch("AlexsMobsWorldCacheMixin", "stannum.alexsMobsReleaseWorld",
                        ServerCachePatcher.WORLD::matches, ServerCachePatcher.WORLD::patch)
                .patch("AlexsMobsSpawnerCacheMixin", "stannum.alexsMobsReleaseSpawners",
                        ServerCachePatcher.WHALES::matches, ServerCachePatcher.WHALES::patch)
                .mixin("AlexsMobsCrowCircleCropsMixin", "stannum.alexsMobsFastCrowAi", p ->
                        p.hasClass(cropGoal)
                                && !p.hasMethod(cropGoal, "m_25626_", "()Z")
                                && p.methodReadsStaticField(cropGoal, "m_6465_",
                                "(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;)Z",
                                "com/github/alexthe666/alexsmobs/misc/AMTagRegistry", "CROW_FOODBLOCKS",
                                "Lnet/minecraft/tags/TagKey;")
                                && p.hasField("net.minecraft.world.entity.ai.goal.MoveToBlockGoal", "f_25606_", "I")
                                && p.hasField("net.minecraft.world.entity.ai.goal.MoveToBlockGoal", "f_25607_", "I"))
                .mixin("AlexsMobsCrowAvoidPumpkinsMixin", "stannum.alexsMobsFastCrowAi", p ->
                        p.hasField(pumpkinGoal, "searchLength", "I")
                                && p.hasField(pumpkinGoal, "destinationBlock", "Lnet/minecraft/core/BlockPos;")
                                && p.hasField(pumpkinGoal, "this$0", "Lcom/github/alexthe666/alexsmobs/entity/EntityCrow;")
                                && p.hasMethod(pumpkinGoal, "searchForDestination", "()Z")
                                && p.methodHasIntConstant(pumpkinGoal, "searchForDestination", "()Z", -8)
                                && p.methodReadsStaticField(pumpkinGoal, "isPumpkin",
                                "(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos$MutableBlockPos;)Z",
                                "com/github/alexthe666/alexsmobs/misc/AMTagRegistry", "CROW_FEARS",
                                "Lnet/minecraft/tags/TagKey;"))
                .mixin("AlexsMobsCrowMixin", "stannum.alexsMobsFastCrowAi", p ->
                        p.hasMethod(crow, "getCrowGround", "(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/core/BlockPos;")
                                && p.methodHasIntConstant(crow, "getCrowGround",
                                "(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/core/BlockPos;", -64)
                                && p.hasMethod(crow, "isOverWater", "()Z")
                                && p.methodHasIntConstant(crow, "isOverWater", "()Z", -64))
                .build();
    }

    static MixinModule mowziesMobs() {
        return MixinModule.forMod("mowziesmobs", "mowziesmobs", "Mowzie's Mobs", "mowziesmobs")
                .anchors(FastNoiseColumnPatcher.TARGET, TamedAvoidGoalPatcher.TARGET,
                        AdvancedModelBoxArenaPatcher.ADVANCED_RENDERER_TARGET)
                .serverGroup(List.of("WroughtnautColumnMixin"), "stannum.mowzieNoiseColumns", FastNoiseColumnPatcher::matches)
                .serverGroup(List.of("TamedAvoidGoalMixin"), "stannum.mowzieTamedAvoidGoal", TamedAvoidGoalPatcher::matches)
                .group(List.of("LlibraryModelBoxMixin", "LlibraryAdvancedModelRendererMixin", "LlibraryBasicModelRendererMixin"),
                        AdvancedModelBoxArenaPatcher.PROPERTY, AdvancedModelBoxArenaPatcher::matches)
                .build();
    }

    static MixinModule bossesOfMassDestruction() {
        return MixinModule.forMod("bosses_of_mass_destruction", "bomd", "Bosses of Mass Destruction", "bosses_of_mass_destruction")
                .anchors(BmdMobWardPatcher.TARGET)
                .serverGroup(List.of("BmdChunkBlockCacheMixin", "BmdMobWardMixin"), "stannum.bmdMobWardScan",
                        BmdMobWardPatcher::matches)
                .build();
    }

    static MixinModule champions() {
        return MixinModule.forMod("champions", "champions", "Champions", "champions")
                .anchors(ChampionHudProfilerPatcher.TARGET)
                .mixin("ChampionHudProfilerMixin", "stannum.championsHudProfiler", ChampionHudProfilerPatcher::matches)
                .build();
    }

    static MixinModule cagedMobs() {
        return MixinModule.forMod("cagedmobs", "cagedmobs", "Caged Mobs", "cagedmobs")
                .anchors(CagedMobsShadowPatcher.MOB_CAGE_RENDERER)
                .mixin("CagedMobsShadowMixin", CagedMobsShadowCompat.CAGED_MOBS_PROPERTY,
                        CagedMobsShadowPatcher::matchesCagedMobs)
                .build();
    }

    private static boolean hasPackedBoxConstructor(BytecodeProbe probe, String owner) {
        return probe.hasMethod(owner, "<init>", "(IIFFFFFFFFFZFF)V")
                && probe.hasField(owner, "posX1", "F")
                && probe.hasField(owner, "posY1", "F")
                && probe.hasField(owner, "posZ1", "F");
    }

    static MixinModule lionfishApi() {
        String lionBox = "com.github.L_Ender.lionfishapi.client.model.tools.LionfishModelRenderUtils$ModelBox";
        String basicPart = "com.github.L_Ender.lionfishapi.client.model.tools.BasicModelPart";
        String basicBox = "com.github.L_Ender.lionfishapi.client.model.tools.BasicModelPart$ModelBox";
        String advBox = "com.github.L_Ender.lionfishapi.client.model.tools.AdvancedModelBox";
        String entityMixin = "com.github.L_Ender.lionfishapi.mixin.EntityMixin";

        return MixinModule.forMod("lionfishapi", "lionfishapi", "LionfishAPI", "lionfishapi")
                .anchors(advBox, basicPart, entityMixin)
                .group(List.of("LionfishModelBoxMixin", "LionfishBasicModelBoxMixin", "LionfishAdvancedModelBoxMixin"),
                        "stannum.lionfishFastBoxes", p ->
                        p.hasClass("net.caffeinemc.mods.sodium.api.vertex.format.common.ModelVertex")
                                && hasPackedBoxConstructor(p, lionBox)
                                && hasPackedBoxConstructor(p, basicBox)
                                && p.hasField(basicPart, "xScale", "F")
                                && p.hasField(basicPart, "yScale", "F")
                                && p.hasField(basicPart, "zScale", "F")
                                && p.hasField(basicPart, "showModel", "Z")
                                && p.hasField(advBox, "scaleChildren", "Z")
                                && p.hasField(advBox, "cubeList", "Lit/unimi/dsi/fastutil/objects/ObjectList;")
                                && p.hasField(advBox, "childModels", "Lit/unimi/dsi/fastutil/objects/ObjectList;")
                                && p.hasMethod(advBox, "translateAndRotate",
                                "(Lcom/mojang/blaze3d/vertex/PoseStack;)V")
                                && p.hasMethod(advBox, "doRender",
                                "(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;"
                                        + "Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V")
                                && p.hasMethod(advBox, "render",
                                "(Lcom/mojang/blaze3d/vertex/PoseStack;"
                                        + "Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V"))
                .mixin("LionfishEntityFluidMixin", "stannum.lionfishFastFluid", p ->
                        p.hasClass("com.github.L_Ender.lionfishapi.server.event.StandOnFluidEvent")
                                && p.hasMethod(entityMixin, "fluidCollision",
                                "(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;"))
                .mixin("LionfishFluidRenderTypeHookMixin", FluidRenderTypeEventBytecodePatcher.PROPERTY,
                        FluidRenderTypeEventBytecodePatcher::isLionfishCompatible)
                .build();
    }

    static MixinModule cataclysm() {
        String voidRune = "com.github.L_Ender.cataclysm.entity.projectile.Void_Rune_Entity";
        String voidForgeOld = "com.github.L_Ender.cataclysm.items.void_forge";
        String voidForgeNew = "com.github.L_Ender.cataclysm.items.Void_forge";
        String screenShake = "com.github.L_Ender.cataclysm.entity.effect.ScreenShake_Entity";
        String clientEvent = "com.github.L_Ender.cataclysm.client.event.ClientEvent";
        String cmConfig = "com.github.L_Ender.cataclysm.config.CMConfig";
        String cmCommonVoidForge = "com.github.L_Ender.cataclysm.config.CMCommonConfig$VoidForge";
        String cmClientConfig = "com.github.L_Ender.cataclysm.config.CMClientConfig";
        String modSounds = "com.github.L_Ender.cataclysm.init.ModSounds";
        String modEffect = "com.github.L_Ender.cataclysm.init.ModEffect";
        String modItems = "com.github.L_Ender.cataclysm.init.ModItems";
        String modCaps = "com.github.L_Ender.cataclysm.init.ModCapabilities";
        String itemRenderer = "com.github.L_Ender.cataclysm.client.render.CMItemstackRenderer";
        String skullRenderer = "com.github.L_Ender.cataclysm.client.render.blockentity.Cataclysm_Skull_Block_Renderer";
        String maledictus =
                "com.github.L_Ender.cataclysm.entity.InternalAnimationMonster.IABossMonsters.Maledictus.Maledictus_Entity";
        String aptrgangr =
                "com.github.L_Ender.cataclysm.entity.InternalAnimationMonster.Draugar.Aptrgangr_Entity";
        String clawdian =
                "com.github.L_Ender.cataclysm.entity.InternalAnimationMonster.AcropolisMonsters.Clawdian_Entity";

        String useOnDesc = "(Lnet/minecraft/world/item/context/UseOnContext;)Lnet/minecraft/world/InteractionResult;";
        String spawnFangsDesc = "(DDDIFILnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;)Z";
        String cameraSetupDesc = "(Lnet/minecraftforge/client/event/ViewportEvent$ComputeCameraAngles;)V";
        String bewlrDesc = "(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;"
                + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                + "Lnet/minecraft/client/renderer/MultiBufferSource;II)V";
        String skullDesc309 = "(Lnet/minecraft/core/Direction;FF"
                + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                + "Lnet/minecraft/client/renderer/MultiBufferSource;I"
                + "Lcom/github/L_Ender/cataclysm/client/model/block/Cataclysm_Skull_Model_Base;"
                + "Lnet/minecraft/client/renderer/RenderType;)V";
        String skullDesc331 = "(Lnet/minecraft/core/Direction;FF"
                + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                + "Lnet/minecraft/client/renderer/MultiBufferSource;I"
                + "Lnet/minecraft/client/model/SkullModelBase;"
                + "Lnet/minecraft/client/renderer/RenderType;"
                + "Lnet/minecraft/world/level/block/SkullBlock$Type;Z)V";

        return MixinModule.forMod("cataclysm", "cataclysm", "L_Ender's Cataclysm", "cataclysm")
                .anchors(voidRune, voidForgeOld, voidForgeNew, itemRenderer)
                .mixin("ModelPoseResetCataclysmMixin", ModelPoseResetPatcher.PROPERTY,
                        p -> ModelPoseResetPatcher.matchesAccess(p) && ModelPoseResetPatcher.matches(p, ModelPoseResetPatcher.CATACLYSM))
                .mixin("CataclysmVoidRuneMixin", "stannum.cataclysmFastVoidRune", p ->
                        p.hasField(voidRune, "warmupDelayTicks", "I")
                                && p.hasField(voidRune, "sentSpikeEvent", "Z")
                                && p.hasField(voidRune, "lifeTicks", "I")
                                && p.hasField(voidRune, "clientSideAttackStarted", "Z")
                                && p.hasField(voidRune, "activateProgress", "F")
                                && p.hasField(voidRune, "prevactivateProgress", "F")
                                && p.hasMethod(voidRune, "isActivate", "()Z")
                                && p.hasMethod(voidRune, "setActivate", "(Z)V")
                                && p.hasMethod(voidRune, "m_8119_", "()V")
                                && p.hasMethod(voidRune, "damage", "(Lnet/minecraft/world/entity/LivingEntity;)V")
                                && p.hasMethod(voidRune, "m_7822_", "(B)V")
                                && p.hasField(modSounds, "VOID_RUNE_RISING",
                                "Lnet/minecraftforge/registries/RegistryObject;"))
                .mixin("CataclysmVoidForgeMixin", "stannum.cataclysmFastVoidForge", p -> {
                    boolean common = p.hasMethod(screenShake, "ScreenShake",
                            "(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/phys/Vec3;FFII)V")
                            && p.hasMethod(voidRune, "<init>",
                            "(Lnet/minecraft/world/level/Level;DDDFIFLnet/minecraft/world/entity/LivingEntity;)V");
                    if (!common) {
                        return false;
                    }
                    boolean v309 = p.hasField(cmConfig, "VoidForgeCooldown", "I")
                            && p.hasField(cmConfig, "Voidrunedamage", "D")
                            && p.hasMethod(voidForgeOld, "m_6225_", useOnDesc)
                            && p.hasMethod(voidForgeOld, "spawnFangs", spawnFangsDesc)
                            && p.methodReadsStaticField(voidForgeOld, "m_6225_", useOnDesc,
                            "net/minecraft/sounds/SoundEvents", "f_11913_", "Lnet/minecraft/sounds/SoundEvent;");
                    boolean v331 = p.hasField(cmCommonVoidForge, "cooldown", "I")
                            && p.hasField(cmCommonVoidForge, "runeDamage", "D")
                            && p.hasField(modSounds, "EXPLOSION", "Lnet/minecraftforge/registries/RegistryObject;")
                            && p.hasMethod(voidForgeNew, "m_6225_", useOnDesc)
                            && p.hasMethod(voidForgeNew, "spawnFangs", spawnFangsDesc)
                            && p.methodReadsStaticField(voidForgeNew, "m_6225_", useOnDesc,
                            modSounds, "EXPLOSION", "Lnet/minecraftforge/registries/RegistryObject;");
                    return v309 || v331;
                })
                .group(List.of("CataclysmScreenShakeTrackerMixin", "CataclysmScreenShakeCameraMixin"),
                        "stannum.cataclysmScreenShakeIndex", p ->
                        p.hasClass(screenShake)
                                && p.hasClass(maledictus)
                                && p.hasClass(aptrgangr)
                                && (p.hasField(cmConfig, "ScreenShake", "Z")
                                || p.hasField(cmClientConfig, "ScreenShake", "Z"))
                                && p.hasField(modEffect, "EFFECTSTUN",
                                "Lnet/minecraftforge/registries/RegistryObject;")
                                && p.hasMethod("net.minecraft.world.entity.Entity", "onAddedToWorld", "()V")
                                && p.hasMethod("net.minecraft.world.entity.Entity", "onRemovedFromWorld", "()V")
                                && p.hasMethod(screenShake, "getShakeAmount",
                                "(Lnet/minecraft/world/entity/player/Player;F)F")
                                && p.hasMethod(clientEvent, "onCameraSetup", cameraSetupDesc)
                                && p.methodOnlyHasInstanceOfs(clientEvent, "onCameraSetup", cameraSetupDesc,
                                List.of(maledictus, aptrgangr, clawdian))
                                && (!p.methodHasInstanceOf(clientEvent, "onCameraSetup", cameraSetupDesc, clawdian)
                                || p.hasClass(clawdian)))
                .mixin("CataclysmCapabilitiesMixin", "stannum.cataclysmFastCapabilities", p ->
                        p.hasMethod(modCaps, "getCapability",
                                "(Lnet/minecraft/world/entity/Entity;"
                                        + "Lnet/minecraftforge/common/capabilities/Capability;)Ljava/lang/Object;"))
                .mixin("CataclysmItemRendererMixin", "stannum.cataclysmFastItemRenderer", p ->
                        p.hasField(modItems, "VOID_FORGE", "Lnet/minecraftforge/registries/RegistryObject;")
                                && p.hasField(itemRenderer, "VOID_FORGE_MODEL",
                                "Lcom/github/L_Ender/cataclysm/client/model/item/Void_Forge_Model;")
                                && p.hasField(itemRenderer, "VOID_FORGE_TEXTURE",
                                "Lnet/minecraft/resources/ResourceLocation;")
                                && p.hasField(itemRenderer, "VOID_FORGE_LAYER_TEXTURE",
                                "Lnet/minecraft/resources/ResourceLocation;")
                                && p.hasMethod(itemRenderer, "m_108829_", bewlrDesc)
                                && p.methodCalls(itemRenderer, "m_108829_", bewlrDesc,
                                "com/mojang/blaze3d/vertex/PoseStack", "m_85849_", "()V")
                                && (p.methodCalls(itemRenderer, "m_108829_", bewlrDesc,
                                skullRenderer, "renderSkull", skullDesc309)
                                || p.methodCalls(itemRenderer, "m_108829_", bewlrDesc,
                                skullRenderer, "renderSkull", skullDesc331)))
                .mixin("CataclysmRenderPropertiesMixin", "stannum.cataclysmFastItemRenderer", p ->
                        p.hasClass(itemRenderer)
                                && p.hasMethod("com.github.L_Ender.cataclysm.client.render.item.CMItemRenderProperties",
                                "getCustomRenderer",
                                "()Lnet/minecraft/client/renderer/BlockEntityWithoutLevelRenderer;"))
                .build();
    }
}
