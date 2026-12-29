package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static org.objectweb.asm.Opcodes.*;

final class GoetyRenderMixins {
    private static final String ARMOR_METHOD = "(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;"
            + "Lnet/minecraft/world/entity/EquipmentSlot;Lnet/minecraft/client/model/HumanoidModel;)Lnet/minecraft/client/model/HumanoidModel;";
    private static final String MODEL_PACKAGE = "com/Polarice3/Goety/client/render/model/";
    private static final String MODEL_CTOR = "(Lnet/minecraft/client/model/geom/ModelPart;)V";
    private static final String KNIGHT_MODEL = "CursedKnightArmorModel";
    private static final String NEW_KNIGHT_MODEL = "CursedKnightArmorNewModel";

    private static final String[] GOETY_COMMON_SETUP_ANIM_MODELS = {
            "ArmoredIllagerModel", "BeastHeadModel", "BlackBeastModel", "BlackguardModel",
            "BlastlingModel", "BoundIllagerAnimatedModel", "CarrionMaggotModel", "CrusherModel",
            "CryologerModel", "DrownedNecromancerModel", "EarthFistModel", "EnderKeeperModel",
            "EndersentModel", "EntangleVinesModel", "GeomancerModel", "GnasherModel",
            "GraveGolemModel", "GulfTentacleModel", "IceGolemModel", "IceologerModel",
            "IllagerServantModel", "LeapleafModel", "MinionModel", "MinisterModel",
            "MinistrosityModel", "NecromancerModel", "PikerModel", "PoisonQuillVineModel",
            "PreacherModel", "QuickGrowingVineModel", "ReaperModel", "RedstoneCubeModel",
            "RedstoneGolemModel", "RedstoneMonstrosityModel", "SnarelingModel", "SquallGolemModel",
            "StormCasterModel", "TidalSurgeModel", "TridentStormModel", "VanguardModel",
            "ViciousPikeModel", "VizierModel", "WatchlingModel", "WhispererModel",
            "WightModel", "WildfireModel", "WindCallerModel", "WitherNecromancerModel",
            "WraithModel"
    };

    private static final String[] GOETY_COMMON_M6973_MODELS = {
            "BroodMotherModel", "IceBouquetModel", "ModSpiderModel",
            "PrisonerModel", "SpiderEggModel", "WebSpiderModel"
    };

    private static final String[] GOETY_MODERN_SETUP_ANIM_MODELS = {
            "EnchanterModel", "FlameConstructModel", "GraveMonstrosityModel",
            "ImperialGuardModel", "MasterFangModel", "RogueguardModel", "RoyalGuardModel"
    };

    private static final String[] GOETY_MODERN_M6973_MODELS = {
            "HeresiarchModel", "ReprobateModel"
    };

    private static boolean allGoetyModelsCallResetStream(
            BytecodeProbe p, String[] simpleNames, String methodName, String methodDesc) {
        for (String s : simpleNames) {
            if (!p.methodCalls("com.Polarice3.Goety.client.render.model." + s, methodName, methodDesc,
                    "net/minecraft/client/model/geom/ModelPart", "m_171331_", "()Ljava/util/stream/Stream;")) {
                return false;
            }
        }
        return true;
    }

    private GoetyRenderMixins() {}

    private static boolean armorLayout(BytecodeProbe probe, String armor, String... models) {
        String owner = "com.Polarice3.Goety.common.items.armor." + armor + "$1";
        for (String model : models) {
            if (!probe.hasMethod(MODEL_PACKAGE + model, "<init>", MODEL_CTOR)
                    || !probe.methodCallsOnce(owner, "getHumanoidArmorModel", ARMOR_METHOD,
                            INVOKESPECIAL, MODEL_PACKAGE + model, "<init>", MODEL_CTOR)) {
                return false;
            }
        }
        return probe.resolveMethod(owner, "getHumanoidArmorModel", ARMOR_METHOD,
                method -> method.name.equals("getHumanoidArmorModel") && matchesArmorBakes(method, models)) != null;
    }

    // Each bake must feed the matching constructor, in order, through the same local variable.
    private static boolean matchesArmorBakes(MethodNode method, String[] models) {
        var instructions = BytecodeInstructions.of(method);
        var code = instructions.code();
        var bake = member(INVOKEVIRTUAL, "net/minecraft/client/model/geom/EntityModelSet", "m_171103_",
                "(Lnet/minecraft/client/model/geom/ModelLayerLocation;)Lnet/minecraft/client/model/geom/ModelPart;");
        int index = 0;
        for (int i = 0; i < code.length; i++) {
            if (!bake.test(code[i])) continue;
            if (index == models.length || i + 1 == code.length || !(code[i + 1] instanceof VarInsnNode root)) {
                return false;
            }
            String name = models[index++];
            if (name.equals(KNIGHT_MODEL) || name.equals(NEW_KNIGHT_MODEL)) {
                String layer = name.equals(KNIGHT_MODEL) ? "CURSED_KNIGHT_ARMOR" : "CURSED_KNIGHT_ARMOR_NEW";
                if (i < 3 || !armorLayer(code[i - 3], layer + "_INNER")
                        || !armorLayer(code[i - 1], layer + "_OUTER")) return false;
            }
            String model = MODEL_PACKAGE + name;
            if (!instructions.matches(i, List.of(bake, opcode(ASTORE),
                    n -> n instanceof TypeInsnNode type && type.getOpcode() == NEW && type.desc.equals(model),
                    opcode(DUP), variable(ALOAD, root.var), member(INVOKESPECIAL, model, "<init>", MODEL_CTOR)))) {
                return false;
            }
        }
        return index == models.length;
    }

    private static boolean armorLayer(AbstractInsnNode node, String name) {
        return member(GETSTATIC, "com/Polarice3/Goety/client/render/ModModelLayer", name,
                "Lnet/minecraft/client/model/geom/ModelLayerLocation;").test(node);
    }

    static void register(MixinModule.Builder module) {
        String modelCacheProp = "stannum.goetyModelCache";
        String trackerProp = "stannum.goetyEntityTracker";
        String frameCacheProp = "stannum.goetyRenderFrameCache";
        String batchProp = "stannum.goetyParticleBatch";
        String mathProp = "stannum.goetyFastParticleMath";

        module.group(List.of(
                        "GoetyRenderTallSkullMixin",
                        "GoetyRenderRedstoneGolemSkullMixin",
                        "GoetyRenderGraveGolemSkullMixin",
                        "GoetyRenderRedstoneMonstrosityHeadMixin",
                        "GoetyRenderPlushieMixin"
                ), modelCacheProp, p ->
                        p.methodCalls("com.Polarice3.Goety.client.render.block.TallSkullBlockEntityRenderer",
                                "renderSkull", null,
                                "net/minecraft/client/model/geom/EntityModelSet", "m_171103_",
                                "(Lnet/minecraft/client/model/geom/ModelLayerLocation;)Lnet/minecraft/client/model/geom/ModelPart;")
                                && p.methodCalls("com.Polarice3.Goety.client.render.block.RedstoneGolemSkullBlockEntityRenderer",
                                "renderSkull", null,
                                "net/minecraft/client/model/geom/EntityModelSet", "m_171103_",
                                "(Lnet/minecraft/client/model/geom/ModelLayerLocation;)Lnet/minecraft/client/model/geom/ModelPart;")
                                && p.methodCalls("com.Polarice3.Goety.client.render.block.GraveGolemSkullBlockEntityRenderer",
                                "renderSkull", null,
                                "net/minecraft/client/model/geom/EntityModelSet", "m_171103_",
                                "(Lnet/minecraft/client/model/geom/ModelLayerLocation;)Lnet/minecraft/client/model/geom/ModelPart;")
                                && p.methodCalls("com.Polarice3.Goety.client.render.block.RedstoneMonstrosityHeadBlockEntityRenderer",
                                "renderSkull", null,
                                "net/minecraft/client/model/geom/EntityModelSet", "m_171103_",
                                "(Lnet/minecraft/client/model/geom/ModelLayerLocation;)Lnet/minecraft/client/model/geom/ModelPart;")
                                && p.hasMethod("com.Polarice3.Goety.client.render.block.PlushieBlockEntityRenderer",
                                "getTexture",
                                "(Lnet/minecraft/world/level/block/state/BlockState;)Lnet/minecraft/resources/ResourceLocation;"))
                .mixin("GoetyRenderGraveMonstrosityHeadMixin", modelCacheProp, p ->
                        p.methodCalls("com.Polarice3.Goety.client.render.block.GraveMonstrosityHeadBlockEntityRenderer",
                                "renderSkull", null,
                                "net/minecraft/client/model/geom/EntityModelSet", "m_171103_",
                                "(Lnet/minecraft/client/model/geom/ModelLayerLocation;)Lnet/minecraft/client/model/geom/ModelPart;")
                                && p.methodCalls("com.Polarice3.Goety.client.render.block.GraveMonstrosityHeadBlockEntityRenderer",
                                "renderItemSkull", null,
                                "net/minecraft/client/model/geom/EntityModelSet", "m_171103_",
                                "(Lnet/minecraft/client/model/geom/ModelLayerLocation;)Lnet/minecraft/client/model/geom/ModelPart;"))
                .mixin("GoetyRenderBlackIronArmorMixin", modelCacheProp,
                        p -> armorLayout(p, "BlackIronArmor", "BlackIronArmorModel"))
                .mixin("GoetyRenderCursedKnightArmorMixin", modelCacheProp,
                        p -> armorLayout(p, "CursedKnightArmor", KNIGHT_MODEL)
                                || armorLayout(p, "CursedKnightArmor", NEW_KNIGHT_MODEL, KNIGHT_MODEL))
                .mixin("GoetyRenderCursedKnightNewArmorMixin", modelCacheProp,
                        p -> armorLayout(p, "CursedKnightArmor", NEW_KNIGHT_MODEL, KNIGHT_MODEL))
                .mixin("GoetyRenderCursedPaladinArmorMixin", modelCacheProp,
                        p -> armorLayout(p, "CursedPaladinArmor", "CursedPaladinArmorModel"))
                .mixin("GoetyRenderDarkArmorMixin", modelCacheProp,
                        p -> armorLayout(p, "DarkArmor", "DarkArmorModel")
                                && p.hasField("com.Polarice3.Goety.client.render.model.DarkArmorModel", "cape",
                                "Lnet/minecraft/client/model/geom/ModelPart;"))
                .mixin("GoetyRenderMaleficHelmMixin", modelCacheProp,
                        p -> armorLayout(p, "MaleficHelm", "MaleficHelmModel"))
                .group(List.of("GoetyRenderWearMixin", "GoetyRenderCuriosTextureMixin"), modelCacheProp, p ->
                        p.hasClass("top.theillusivec4.curios.api.client.ICurioRenderer")
                                && p.methodCalls("com.Polarice3.Goety.client.render.WearRenderer",
                                "render",
                                "(Lnet/minecraft/world/item/ItemStack;Ltop/theillusivec4/curios/api/SlotContext;"
                                        + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                                        + "Lnet/minecraft/client/renderer/entity/RenderLayerParent;"
                                        + "Lnet/minecraft/client/renderer/MultiBufferSource;IFFFFFF)V",
                                "net/minecraft/client/model/geom/EntityModelSet", "m_171103_",
                                "(Lnet/minecraft/client/model/geom/ModelLayerLocation;)Lnet/minecraft/client/model/geom/ModelPart;")
                                && p.hasMethod("com.Polarice3.Goety.client.render.CuriosRenderer",
                                "render", "(Ljava/lang/String;)Lnet/minecraft/resources/ResourceLocation;"))
                .mixin("GoetyRenderModIsterMixin", modelCacheProp, p ->
                        p.hasMethod("com.Polarice3.Goety.client.render.block.ModISTER", "m_108829_",
                                "(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;"
                                        + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                                        + "Lnet/minecraft/client/renderer/MultiBufferSource;II)V")
                                && p.hasClass("com.Polarice3.Goety.common.blocks.entities.CryptChestBlockEntity")
                                && p.hasClass("com.Polarice3.Goety.common.blocks.entities.LoftyChestBlockEntity")
                                && p.hasClass("com.Polarice3.Goety.common.blocks.entities.BlackCrystalBlockEntity"))
                .mixin("GoetyRenderBrewCauldronMixin", "stannum.goetyCauldronGate", p ->
                        p.methodCallsOnce("com.Polarice3.Goety.client.render.block.BrewCauldronRenderer",
                                "render",
                                "(Lcom/Polarice3/Goety/common/blocks/entities/BrewCauldronBlockEntity;F"
                                        + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                                        + "Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
                                "net/minecraft/client/Minecraft", "m_91104_", "()Z"))
                .group(List.of(
                        "GoetyRenderDarkAltarMixin",
                        "GoetyRenderPedestalMixin",
                        "GoetyRenderNecroBrazierMixin",
                        "GoetyRenderArcaMixin"
                ), mathProp, p ->
                        p.hasMethod("com.Polarice3.Goety.client.render.block.DarkAltarRenderer", "shouldRender",
                                "(Lcom/Polarice3/Goety/common/blocks/entities/DarkAltarBlockEntity;"
                                        + "Lnet/minecraft/world/phys/Vec3;)Z")
                                && p.hasMethod("com.Polarice3.Goety.client.render.block.DarkAltarRenderer", "render",
                                "(Lcom/Polarice3/Goety/common/blocks/entities/DarkAltarBlockEntity;F"
                                        + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                                        + "Lnet/minecraft/client/renderer/MultiBufferSource;II)V")
                                && p.hasMethod("com.Polarice3.Goety.client.render.block.PedestalRenderer", "render",
                                "(Lcom/Polarice3/Goety/common/blocks/entities/PedestalBlockEntity;F"
                                        + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                                        + "Lnet/minecraft/client/renderer/MultiBufferSource;II)V")
                                && p.hasMethod("com.Polarice3.Goety.client.render.block.NecroBrazierRenderer", "render",
                                "(Lcom/Polarice3/Goety/common/blocks/entities/NecroBrazierBlockEntity;F"
                                        + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                                        + "Lnet/minecraft/client/renderer/MultiBufferSource;II)V")
                                && p.hasField("com.Polarice3.Goety.client.render.block.ArcaRenderer", "GLASS_CAGE_RENDER",
                                "Lnet/minecraft/client/renderer/RenderType;")
                                && p.hasField("com.Polarice3.Goety.client.render.block.ArcaRenderer", "CORE_RENDER",
                                "Lnet/minecraft/client/renderer/RenderType;")
                                && p.hasField("com.Polarice3.Goety.client.render.block.ArcaRenderer", "cage",
                                "Lnet/minecraft/client/model/geom/ModelPart;")
                                && p.hasField("com.Polarice3.Goety.client.render.block.ArcaRenderer", "core",
                                "Lnet/minecraft/client/model/geom/ModelPart;"))
                .group(List.of("GoetyClientEntityTrackerMixin", "GoetyClientWightLookupMixin"),
                        trackerProp, p ->
                                p.hasMethod("net.minecraft.world.entity.Entity", "onAddedToWorld", "()V")
                                        && p.hasMethod("net.minecraft.world.entity.Entity", "onRemovedFromWorld", "()V")
                                        && p.hasMethod("com.Polarice3.Goety.common.entities.hostile.Wight", "findWight",
                                        "(Lnet/minecraft/world/entity/Entity;Ljava/util/function/Predicate;)"
                                                + "Lcom/Polarice3/Goety/common/entities/hostile/Wight;")
                                        && p.hasClass("com.Polarice3.Goety.common.entities.util.CameraShake"))
                .mixin("GoetyClientEventsMixin", p ->
                        p.hasMethod("com.Polarice3.Goety.client.events.ClientEvents", "renderTick",
                                "(Lnet/minecraftforge/event/TickEvent$RenderTickEvent;)V")
                                && p.methodCalls("com.Polarice3.Goety.client.events.ClientEvents", "onSetupCamera",
                                "(Lnet/minecraftforge/client/event/ViewportEvent$ComputeCameraAngles;)V",
                                "net/minecraft/world/level/Level", "m_45976_",
                                "(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;")
                                && p.methodCalls("com.Polarice3.Goety.client.events.ClientEvents", "renderArm",
                                "(Lnet/minecraftforge/client/event/RenderArmEvent;)V",
                                "net/minecraft/client/model/geom/EntityModelSet", "m_171103_",
                                "(Lnet/minecraft/client/model/geom/ModelLayerLocation;)Lnet/minecraft/client/model/geom/ModelPart;")
                                && p.hasMethod("com.Polarice3.Goety.client.events.ClientEvents", "renderLichHUD",
                                "(Lnet/minecraftforge/client/event/RenderGuiOverlayEvent$Pre;)V")
                                && p.hasMethod("com.Polarice3.Goety.client.events.ClientEvents", "onEntityTick",
                                "(Lnet/minecraftforge/event/entity/living/LivingEvent$LivingTickEvent;)V")
                                && p.hasField("com.Polarice3.Goety.init.ModTags$EntityTypes", "GLOBAL_MUSIC_BOSS",
                                "Lnet/minecraft/tags/TagKey;")
                                && p.hasMethod("com.Polarice3.Goety.client.events.ClientEvents", "RenderWorldLast",
                                "(Lnet/minecraftforge/client/event/RenderLevelStageEvent;)V"))
                .mixin("GoetyClientWandFocusCacheMixin", frameCacheProp, p ->
                        GoetyFocusCompatibility.canCacheHands(p) && GoetyMixinModules.usesLegacyFocus(p, "findFocus",
                                "(Lnet/minecraft/world/entity/LivingEntity;)Lnet/minecraft/world/item/ItemStack;"))
                .mixin("GoetyClientCommandHornCacheMixin", frameCacheProp, p ->
                        p.hasMethod("com.Polarice3.Goety.common.items.magic.CommandHorn", "getEntities",
                                "(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;)Ljava/util/List;"))
                .mixin("GoetyClientPlinthHooksMixin", "stannum.goetyPlinthPeek", p ->
                        p.hasField("net.minecraft.world.entity.Entity", "persistentData", "Lnet/minecraft/nbt/CompoundTag;")
                                && p.hasMethod("com.Polarice3.Goety.common.blocks.entities.PlinthHooks",
                                "isResting", "(Lnet/minecraft/world/entity/Entity;)Z")
                                && p.hasMethod("com.Polarice3.Goety.common.blocks.entities.PlinthHooks",
                                "thawClient", "(Lnet/minecraft/world/entity/Mob;)V")
                                && p.hasMethod("com.Polarice3.Goety.common.blocks.entities.PlinthHooks",
                                "getPlinth", "(Lnet/minecraft/world/entity/Mob;)Lnet/minecraft/core/GlobalPos;")
                                && p.hasMethod("com.Polarice3.Goety.common.blocks.entities.PlinthHooks",
                                "clearPlinth", "(Lnet/minecraft/world/entity/Mob;)V")
                                && p.hasMethod("com.Polarice3.Goety.common.blocks.entities.PlinthHooks",
                                "recentlyWoke", "(Lnet/minecraft/world/entity/Mob;)Z"))
                .group(List.of(
                        "GoetyRenderModelPoseResetMixin",
                        "GoetyRenderEntityModelPoseResetMixin",
                        "GoetyRenderSkeletonWolfPoseResetMixin",
                        "GoetyRenderNamelessStaffPoseResetMixin",
                        "GoetyRenderRGEmissiveLayerMixin"
                ), "stannum.fastModelPartReset", p ->
                        allGoetyModelsCallResetStream(p, GOETY_COMMON_SETUP_ANIM_MODELS, "setupAnim", null)
                                && allGoetyModelsCallResetStream(p, GOETY_COMMON_M6973_MODELS, "m_6973_",
                                "(Lnet/minecraft/world/entity/Entity;FFFFF)V")
                                && p.methodCalls("com.Polarice3.Goety.client.render.model.SkeletonWolfModel",
                                "prepareMobModel",
                                "(Lcom/Polarice3/Goety/common/entities/ally/undead/skeleton/SkeletonWolf;FFF)V",
                                "net/minecraft/client/model/geom/ModelPart", "m_171331_", "()Ljava/util/stream/Stream;")
                                && p.methodCalls("com.Polarice3.Goety.client.render.model.NamelessStaffModel",
                                "animate", "(F)V",
                                "net/minecraft/client/model/geom/ModelPart", "m_171331_", "()Ljava/util/stream/Stream;")
                                && p.methodCalls("com.Polarice3.Goety.client.render.layer.RGEmissiveLayer",
                                "onlyDrawSelectedParts", "()V",
                                "net/minecraft/client/model/geom/ModelPart", "m_171331_", "()Ljava/util/stream/Stream;")
                                && p.methodCalls("com.Polarice3.Goety.client.render.layer.RGEmissiveLayer",
                                "resetDrawForAllParts", "()V",
                                "net/minecraft/client/model/geom/ModelPart", "m_171331_", "()Ljava/util/stream/Stream;"))
                .group(List.of(
                        "GoetyRenderModernModelPoseResetMixin",
                        "GoetyRenderModernEntityModelPoseResetMixin",
                        "GoetyRenderSarcophagusMixin"
                ), "stannum.fastModelPartReset", p ->
                        allGoetyModelsCallResetStream(p, GOETY_MODERN_SETUP_ANIM_MODELS, "setupAnim", null)
                                && allGoetyModelsCallResetStream(p, GOETY_MODERN_M6973_MODELS, "m_6973_",
                                "(Lnet/minecraft/world/entity/Entity;FFFFF)V")
                                && p.methodCalls("com.Polarice3.Goety.client.render.block.SarcophagusRenderer",
                                "render", null,
                                "net/minecraft/client/model/geom/ModelPart", "m_171331_", "()Ljava/util/stream/Stream;"))
                .mixin("GoetyRenderHierarchicalArmorLayerMixin", modelCacheProp, p ->
                        p.hasMethod("com.Polarice3.Goety.client.render.layer.HierarchicalArmorLayer", "getArmorResource",
                                "(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/item/ItemStack;"
                                        + "Lnet/minecraft/world/entity/EquipmentSlot;Ljava/lang/String;)"
                                        + "Lnet/minecraft/resources/ResourceLocation;")
                                && p.methodCalls("com.Polarice3.Goety.client.render.layer.HierarchicalArmorLayer", "render",
                                "(Lcom/mojang/blaze3d/vertex/PoseStack;"
                                        + "Lnet/minecraft/client/renderer/MultiBufferSource;I"
                                        + "Lnet/minecraft/world/entity/LivingEntity;FFFFFF)V",
                                "com/Polarice3/Goety/client/render/layer/HierarchicalArmor",
                                "headPartArmors", "()Ljava/lang/Iterable;"))
                .group(List.of("GoetyRenderEnchantSwirlMixin", "GoetyRenderEnchantLayerMixin"),
                        frameCacheProp, p ->
                                p.hasMethod("com.Polarice3.Goety.client.render.ModRenderType", "enchantSwirl",
                                        "(Lnet/minecraft/resources/ResourceLocation;Lnet/minecraft/resources/ResourceLocation;FFFF)"
                                                + "Lnet/minecraft/client/renderer/RenderType;")
                                        && p.hasMethod("com.Polarice3.Goety.client.render.layer.EnchantLayer", "renderEyes",
                                        "(Lnet/minecraft/world/entity/LivingEntity;Lcom/mojang/blaze3d/vertex/PoseStack;"
                                                + "Lnet/minecraft/client/renderer/MultiBufferSource;)V"))
                .mixin("GoetyParticleLightningMixin", "stannum.goetyLightningIdle", p ->
                        p.hasField("com.Polarice3.Goety.client.particles.LightningEffect", "boltEmitters", "Ljava/util/List;")
                                && p.hasMethod("com.Polarice3.Goety.client.particles.LightningEffect", "onWorldRenderLast",
                                "(Lnet/minecraft/client/Camera;FLcom/mojang/blaze3d/vertex/PoseStack;"
                                        + "Lnet/minecraft/client/renderer/RenderBuffers;)V"))
                .mixin("GoetyParticleBatchMixin", batchProp, p ->
                        p.methodCalls("com.Polarice3.Goety.client.particles.WindTrailParticle", "m_5744_",
                                "(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V",
                                "net/minecraft/client/renderer/MultiBufferSource$BufferSource", "m_109911_", "()V")
                                && p.methodCalls("com.Polarice3.Goety.client.particles.WaterStreamParticle", "m_5744_",
                                "(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V",
                                "net/minecraft/client/renderer/MultiBufferSource$BufferSource", "m_109911_", "()V")
                                && p.methodCalls("com.Polarice3.Goety.client.particles.ShootIndicatorParticle", "m_5744_",
                                "(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V",
                                "net/minecraft/client/renderer/MultiBufferSource$BufferSource", "m_109911_", "()V")
                                && p.methodCalls("com.Polarice3.Goety.client.particles.StretchedGodRayParticle", "m_5744_",
                                "(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V",
                                "net/minecraft/client/renderer/MultiBufferSource$BufferSource", "m_109911_", "()V"))
                .mixin("GoetyParticleGodRayLegacyMixin", batchProp, p ->
                        p.methodCalls("com.Polarice3.Goety.client.particles.GodRayParticle", "m_5744_",
                                "(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V",
                                "net/minecraft/client/renderer/MultiBufferSource$BufferSource", "m_109911_", "()V"))
                .group(List.of(
                        "GoetyParticleSmashBatchMixin",
                        "GoetyParticleSlamMixin",
                        "GoetyParticleSphereExplodeMixin"
                ), batchProp, p ->
                        p.hasField("com.Polarice3.Goety.client.particles.SmashParticle", "width", "F")
                                && p.hasField("com.Polarice3.Goety.client.particles.SmashParticle", "height", "F")
                                && p.hasField("com.Polarice3.Goety.client.particles.SmashParticle", "speed", "F")
                                && p.hasMethod("com.Polarice3.Goety.client.particles.SmashParticle", "m_5744_",
                                "(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V")
                                && p.hasField("com.Polarice3.Goety.client.particles.SlamParticle", "size", "F")
                                && p.hasMethod("com.Polarice3.Goety.client.particles.SlamParticle", "m_5744_",
                                "(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V")
                                && p.hasField("com.Polarice3.Goety.client.particles.SphereExplodeParticle", "size", "F")
                                && p.hasMethod("com.Polarice3.Goety.client.particles.SphereExplodeParticle", "m_5744_",
                                "(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V"))
                .group(List.of(
                        "GoetyParticleGroundCircleMixin",
                        "GoetyParticleGeometryMixin",
                        "GoetyRenderTrailMixin"
                ), mathProp, p ->
                        p.hasField("com.Polarice3.Goety.client.particles.GroundCircleParticle",
                                "ROTATION_VECTOR", "Lorg/joml/Vector3f;")
                                && p.hasField("com.Polarice3.Goety.client.particles.GroundCircleParticle",
                                "TRANSFORM_VECTOR", "Lorg/joml/Vector3f;")
                                && p.hasMethod("com.Polarice3.Goety.client.particles.GroundCircleParticle",
                                "renderRotatedParticle",
                                "(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F"
                                        + "Ljava/util/function/Consumer;)V")
                                && p.hasMethod("com.Polarice3.Goety.client.particles.GroundCircleParticle",
                                "makeCornerVertex",
                                "(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lorg/joml/Vector3f;FFI)V")
                                && p.hasMethod("com.Polarice3.Goety.client.particles.GeometricParticle$Geometries",
                                "buildBillBoardGeometry",
                                "(Lnet/minecraft/client/Camera;FDDDDDDFF)[Lorg/joml/Vector3f;")
                                && p.hasMethod("com.Polarice3.Goety.client.particles.GeometricParticle$Geometries",
                                "buildFlatGeometry",
                                "(Lnet/minecraft/client/Camera;FDDDDDDFF)[Lorg/joml/Vector3f;")
                                && p.hasMethod("com.Polarice3.Goety.client.render.visual.TrailRenderer", "render",
                                "(Lcom/Polarice3/Goety/utils/TrailEffect;Lcom/mojang/blaze3d/vertex/VertexConsumer;"
                                        + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                                        + "Lcom/Polarice3/Goety/utils/TrailEffect$TrailOffsetFunction;ZZFFFFFFFFI)V"))
                .group(List.of(
                        "GoetyGuiSoulEnergyMixin",
                        "GoetyGuiRadialMenuMixin"
                ), p ->
                        p.methodCalls("com.Polarice3.Goety.client.gui.overlay.SoulEnergyGui", "drawHUD",
                                "(Lnet/minecraftforge/client/gui/overlay/ForgeGui;Lnet/minecraft/client/gui/GuiGraphics;FII)V",
                                "com/Polarice3/Goety/utils/TotemFinder", "FindTotem",
                                "(Lnet/minecraft/world/entity/player/Player;)Lnet/minecraft/world/item/ItemStack;")
                                && p.hasMethod("com.Polarice3.Goety.client.gui.radial.GenericRadialMenu", "drawPieArc",
                                "(Lcom/mojang/blaze3d/vertex/BufferBuilder;FFFFFFFI)V"))
                .mixin("GoetyGuiCurrentFocusMixin", p ->
                        p.hasField("com.Polarice3.Goety.client.gui.overlay.CurrentFocusGui",
                                "minecraft", "Lnet/minecraft/client/Minecraft;")
                                && p.hasMethod("com.Polarice3.Goety.client.gui.overlay.CurrentFocusGui", "drawHUD",
                                "(Lnet/minecraftforge/client/gui/overlay/ForgeGui;Lnet/minecraft/client/gui/GuiGraphics;FII)V")
                                && !p.hasField("com.Polarice3.Goety.utils.FocusReservation", "renderUndimmed", "Z"));
    }
}
