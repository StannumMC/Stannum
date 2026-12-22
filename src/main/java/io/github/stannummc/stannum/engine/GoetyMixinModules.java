package io.github.stannummc.stannum.engine;

import io.github.stannummc.stannum.engine.render.ModelPoseResetPatcher;

import java.util.List;

final class GoetyMixinModules {
    static final String SOUL_ENERGY_HELPER = "com.Polarice3.Goety.utils.SEHelper";

    private GoetyMixinModules() {}

    // 2.5.61 resolves reserved focuses and updates the holder's focus state during the lookup.
    static boolean usesLegacyFocus(BytecodeProbe probe, String name, String descriptor) {
        String wand = "com/Polarice3/Goety/api/items/magic/IWand";
        return probe.methodCalls("com.Polarice3.Goety.utils.WandUtil", name, descriptor, wand,
                "getFocus", "(Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/world/item/ItemStack;")
                && !probe.methodCalls("com.Polarice3.Goety.utils.WandUtil", name, descriptor, wand,
                "resolveFocus", "(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/LivingEntity;)"
                        + "Lnet/minecraft/world/item/ItemStack;");
    }

    static MixinModule goety() {
        MixinModule.Builder module = MixinModule.forMod("goety", "goety", "Goety", "goety")
                .anchors("com.Polarice3.Goety.Goety", SOUL_ENERGY_HELPER);
        GoetyRenderMixins.register(module);
        GoetyEventMixins.register(module);
        GoetyEntityMixins.register(module);
        return module.build();
    }

    static MixinModule goetyRevelation() {
        String haloLayer = "z1gned.goetyrevelation.client.layer.PlayerHaloLayer";
        String ataHelper = "z1gned.goetyrevelation.util.ATAHelper";
        String cosmicShader = "z1gned.goetyrevelation.client.shader.core.NetherStarShaderInstance";
        String shadersHolder = "z1gned.goetyrevelation.client.event.NetherStarShaders";
        String texturesHelper = "z1gned.goetyrevelation.client.util.NetherStarTextures";

        return MixinModule.forMod("goety_revelation", "goetyrevelation", "Goety: Revelation", "goety_revelation")
                .anchors(ataHelper, haloLayer)
                .mixin("GoetyRevelationHaloLayerMixin", "stannum.goetyRevelationHaloSwirl", p ->
                        p.hasMethod(haloLayer, "render",
                                "(Lcom/mojang/blaze3d/vertex/PoseStack;"
                                        + "Lnet/minecraft/client/renderer/MultiBufferSource;I"
                                        + "Lnet/minecraft/client/player/AbstractClientPlayer;FFFFFF)V")
                                && p.hasMethod("net.minecraft.client.renderer.RenderType", "m_110436_",
                                "(Lnet/minecraft/resources/ResourceLocation;FF)Lnet/minecraft/client/renderer/RenderType;"))
                .mixin("GoetyRevelationHaloCacheMixin", "stannum.goetyRevelationHaloCache", p ->
                        p.hasMethod(ataHelper, "hasHalo", "(Lnet/minecraft/world/entity/LivingEntity;)Z")
                                && p.hasMethod(ataHelper, "hasBrokenHalo", "(Lnet/minecraft/world/entity/LivingEntity;)Z"))
                .mixin("GoetyRevelationCosmicShaderMixin", "stannum.goetyRevelationCosmicShader", p ->
                        p.hasMethod(cosmicShader, "setCosmicIcon", "()V")
                                && p.hasMethod(cosmicShader, "setSampler",
                                "(ILnet/minecraft/resources/ResourceLocation;)V")
                                && p.hasField(shadersHolder, "COSMIC_UVS", "[F")
                                && p.hasField(shadersHolder, "cosmicUVs",
                                "Lz1gned/goetyrevelation/client/uniform/ATAUniform;")
                                && p.hasField(shadersHolder, "cosmicUVs9",
                                "Lz1gned/goetyrevelation/client/uniform/ATAUniform;")
                                && p.hasMethod(texturesHelper, "rl", "(I)Lnet/minecraft/resources/ResourceLocation;"))
                .build();
    }

    static MixinModule revelationFix() {
        String entityMixin = "com.mega.revelationfix.mixin.EntityMixin";
        String standOnFluidEvent = "com.mega.revelationfix.api.event.entity.StandOnFluidEvent";
        String armorMaterials = "com.mega.revelationfix.common.item.armor.ModArmorMaterials";
        String actuallyHurt = "com.mega.revelationfix.util.entity.EntityActuallyHurt";
        String expandedCtx = "com.mega.revelationfix.safe.entity.EntityExpandedContext";
        String syncDataAccessor = "com.mega.revelationfix.mixin.SyncEntityDataAccessor";
        String rf40ClientHandler = "com.mega.revelationfix.common.event.handler.ClientEventHandler";
        String rf49ClientHandler = "com.mega.revelationfix.client.event.handler.ClientEventsHandler";
        String clientConfig = "com.mega.revelationfix.common.config.ClientConfig";
        String trailBuilder = "com.mega.revelationfix.client.renderer.VFRBuilders$WorldVFRTrailBuilder";
        String grRenderTypes = "com.mega.revelationfix.client.citadel.GRRenderTypes";
        String starArrowRenderer = "com.mega.revelationfix.client.renderer.entity.StarArrowRenderer";
        String hellfireRenderer = "com.mega.revelationfix.client.renderer.entity.TheEndHellfireRenderer";
        String apostle = "com.Polarice3.Goety.common.entities.boss.Apostle";
        String rfApostleMixin = "com.mega.revelationfix.mixin.gr.ApostleMixin";
        String apollyonHelper = "z1gned.goetyrevelation.util.ApollyonAbilityHelper";
        String rfHurtByTargetMixin = "com.mega.revelationfix.mixin.HurtByTargetGoalMixin";
        String hurtByTargetEvent = "com.mega.revelationfix.api.event.entity.LivingHurtByTargetGoalEvent$CanUse";
        String deathPerf = "com.mega.revelationfix.common.apollyon.client.ClientDeathPerformance";
        String rfPlayerMixin = "com.mega.revelationfix.mixin.PlayerMixin";
        String commonProxy = "com.mega.revelationfix.proxy.CommonProxy";
        String playerCap = "com.mega.revelationfix.common.capability.entity.GRPlayerCapability";
        String safeClass = "com.mega.revelationfix.common.compat.SafeClass";

        return MixinModule.forMod("revelationfix", "revelationfix", "RevelationFix", "revelationfix")
                .anchors(commonProxy, safeClass, standOnFluidEvent)
                .mixin("RevelationFixJeiTetraMixin", "stannum.revelationFixJeiTetra", p ->
                        p.findMod("tetra") == null
                                && p.methodAllocates("com.mega.revelationfix.common.compat.jei.JeiPlugin",
                                "registerCategories", "(Lmezz/jei/api/registration/IRecipeCategoryRegistration;)V",
                                "com.mega.revelationfix.common.compat.jei.TetraDarkIngotHammerRecipeCategory"))
                .mixin("RevelationFixFluidCollisionMixin", "stannum.revelationFixFluidCollision", p ->
                        p.hasMethod(entityMixin, "fluidCollision",
                                "(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;")
                                && p.hasClass(standOnFluidEvent)
                                && p.hasField(armorMaterials, "APOCALYPTIUM",
                                "Lcom/mega/revelationfix/common/item/armor/ModArmorMaterials;"))
                .group(List.of("RevelationFixEntityActuallyHurtMixin", "RevelationFixEntityExpandedContextMixin"),
                        "stannum.revelationFixHealthSync", p ->
                                p.hasField(actuallyHurt, "entityHealthData",
                                        "Lit/unimi/dsi/fastutil/objects/Object2ObjectOpenHashMap;")
                                        && p.hasField(actuallyHurt, "NULL_DATA",
                                        "Lcom/mega/revelationfix/util/entity/EntityActuallyHurt$IndexAndType;")
                                        && p.hasMethod(actuallyHurt, "checkAndSave",
                                        "(Lnet/minecraft/world/entity/LivingEntity;)"
                                                + "Lcom/mega/revelationfix/util/entity/EntityActuallyHurt$IndexAndType;")
                                        && p.hasMethod(actuallyHurt, "getItem",
                                        "(Lcom/mega/revelationfix/mixin/SyncEntityDataAccessor;"
                                                + "Lnet/minecraft/network/syncher/EntityDataAccessor;)"
                                                + "Lnet/minecraft/network/syncher/SynchedEntityData$DataItem;")
                                        && p.hasClass(syncDataAccessor)
                                        && p.hasMethod(expandedCtx, "<init>",
                                        "(Lnet/minecraft/world/entity/LivingEntity;)V"))
                .mixin("RevelationFixTrailRenderMixin", "stannum.revelationFixTrailRender", p ->
                        p.hasMethod(rf40ClientHandler, "drawTrails",
                                "(Lnet/minecraftforge/client/event/RenderLevelStageEvent;)V")
                                && p.hasField(rf40ClientHandler, "normalStarTrailsBuilder",
                                "Lcom/mega/revelationfix/client/renderer/VFRBuilders$WorldVFRTrailBuilder;")
                                && p.hasField(rf40ClientHandler, "afterParticlePoseStack",
                                "Lcom/mojang/blaze3d/vertex/PoseStack;")
                                && p.hasField(clientConfig, "enableTrailRenderer", "Z")
                                && p.hasField(trailBuilder, "toRender", "Ljava/util/List;")
                                && p.hasMethod(trailBuilder, "create",
                                "()Lcom/mega/revelationfix/client/renderer/VFRBuilders$WorldVFRTrailBuilder;"))
                .mixin("RevelationFixClientTickMixin", "stannum.revelationFixClientTick", p ->
                        p.hasMethod(rf40ClientHandler, "clientTick",
                                "(Lnet/minecraftforge/event/TickEvent$ClientTickEvent;)V")
                                || p.hasMethod(rf49ClientHandler, "clientTick",
                                "(Lnet/minecraftforge/event/TickEvent$ClientTickEvent;)V"))
                .mixin("RevelationFixStarArrowRenderMixin", "stannum.revelationFixEnergySwirl", p ->
                        p.hasMethod(starArrowRenderer, "render",
                                "(Lcom/mega/revelationfix/common/entity/projectile/StarArrow;FF"
                                        + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                                        + "Lnet/minecraft/client/renderer/MultiBufferSource;I)V")
                                && p.hasMethod(grRenderTypes, "m_110436_",
                                "(Lnet/minecraft/resources/ResourceLocation;FF)Lnet/minecraft/client/renderer/RenderType;"))
                .mixin("RevelationFixHellfireRenderMixin", "stannum.revelationFixEnergySwirl", p ->
                        p.hasMethod(hellfireRenderer, "render",
                                "(Lcom/Polarice3/Goety/common/entities/projectiles/Hellfire;FF"
                                        + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                                        + "Lnet/minecraft/client/renderer/MultiBufferSource;I)V")
                                && p.hasMethod(grRenderTypes, "m_110436_",
                                "(Lnet/minecraft/resources/ResourceLocation;FF)Lnet/minecraft/client/renderer/RenderType;"))
                .mixin("RevelationFixApostleMixin", "stannum.revelationFixApostle", p ->
                        p.hasClass(apostle)
                                && p.hasMethod(apostle, "isInNether", "()Z")
                                && p.hasClass(apollyonHelper)
                                && p.hasMethod(rfApostleMixin, "tickAbility",
                                "(Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V")
                                && p.hasMethod(rfApostleMixin, "netherUpgrade",
                                "(Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V")
                                && p.hasMethod(rfApostleMixin, "allTitlesApostle_1_20_1$getNameComponent",
                                "()Lnet/minecraft/network/chat/Component;"))
                .mixin("RevelationFixHurtByTargetMixin", "stannum.revelationFixHurtByTarget", p ->
                        p.hasClass(hurtByTargetEvent)
                                && p.hasMethod(rfHurtByTargetMixin, "canUse$head",
                                "(Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;)V")
                                && p.hasMethod(rfHurtByTargetMixin, "canUse$beforeIgnore",
                                "(Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;)V")
                                && p.hasMethod(rfHurtByTargetMixin, "canUse$tail",
                                "(Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;)V"))
                .mixin("RevelationFixDeathRenderMixin", "stannum.revelationFixDeathRender", p ->
                        p.hasMethod(deathPerf, "apollyonDeath",
                                "(Lnet/minecraftforge/client/event/RenderLivingEvent;)V"))
                .mixin("RevelationFixPlayerAttributeModeMixin", "stannum.revelationFixAttributeMode", p ->
                        p.hasMethod(rfPlayerMixin, "revelationfix$isBaseAttributeMode", "()Z")
                                && p.hasMethod(commonProxy, "getPlayerCapOptional",
                                "(Lnet/minecraft/world/entity/player/Player;)"
                                        + "Lnet/minecraftforge/common/util/LazyOptional;")
                                && p.hasMethod(playerCap, "isDefaultAttributeMode", "()Z"))
                .mixin("RevelationFixSpellGoalCacheMixin", "stannum.revelationFixSpellGoalCache", p ->
                        p.hasMethod(safeClass, "isSpellGoal", "(Lnet/minecraft/world/entity/ai/goal/Goal;)Z"))
                .build();
    }

    static MixinModule goetyCataclysm() {
        String enderSkullRenderer = "com.Polarice3.goety_cataclysm.client.render.block.EnderGolemSkullBlockEntityRenderer";
        String nmHeadRenderer = "com.Polarice3.goety_cataclysm.client.render.block.NMHeadBlockEntityRenderer";
        String nmHeadModel = "com.Polarice3.goety_cataclysm.client.render.model.NMHeadModel";
        String gcBlockLayer = "com.Polarice3.goety_cataclysm.client.render.block.GCBlockLayer";
        String witherMissile = "com.Polarice3.goety_cataclysm.common.entities.projectiles.WitherHomingMissile";
        String golemTypes = "com.Polarice3.goety_cataclysm.init.GCGolemTypes";
        String gcEvents = "com.Polarice3.goety_cataclysm.common.events.GCEvents";
        String monstrosity = "com.Polarice3.goety_cataclysm.common.entities.ally.golem.NetheriteMonstrosityServant";
        String abyssOrb = "com.Polarice3.goety_cataclysm.common.entities.projectiles.AbyssOrb";
        String stormSerpent = "com.Polarice3.goety_cataclysm.common.entities.projectiles.StormSerpent";
        String abyssMark = "com.Polarice3.goety_cataclysm.common.entities.util.AbyssMark";
        String voidVortex = "com.Polarice3.goety_cataclysm.common.entities.projectiles.VoidVortex";
        String abyssPortal = "com.Polarice3.goety_cataclysm.common.entities.util.AbyssPortal";
        String dimensionalRift = "com.Polarice3.goety_cataclysm.common.entities.util.DimensionalRift";

        String renderSkullDesc = "(Lnet/minecraft/core/Direction;FLcom/mojang/blaze3d/vertex/PoseStack;"
                + "Lnet/minecraft/client/renderer/MultiBufferSource;I)V";
        String renderItemSkullDesc = "(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/core/Direction;F"
                + "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V";

        String[] hierarchicalModels = {
                "com.Polarice3.goety_cataclysm.client.render.model.AncientRemnantServantModel",
                "com.Polarice3.goety_cataclysm.client.render.model.AptrgangrServantModel",
                "com.Polarice3.goety_cataclysm.client.render.model.CindariaServantModel",
                "com.Polarice3.goety_cataclysm.client.render.model.ClawdianServantModel",
                "com.Polarice3.goety_cataclysm.client.render.model.DraugrNecromancerModel",
                "com.Polarice3.goety_cataclysm.client.render.model.DraugrServantModel",
                "com.Polarice3.goety_cataclysm.client.render.model.EliteDraugrServantModel",
                "com.Polarice3.goety_cataclysm.client.render.model.FlareBombModel",
                "com.Polarice3.goety_cataclysm.client.render.model.HippocamtusServantModel",
                "com.Polarice3.goety_cataclysm.client.render.model.IgnitedBerserkerServantModel",
                "com.Polarice3.goety_cataclysm.client.render.model.KobolediatorServantModel",
                "com.Polarice3.goety_cataclysm.client.render.model.NMServantModel",
                "com.Polarice3.goety_cataclysm.client.render.model.ProwlerServantModel",
                "com.Polarice3.goety_cataclysm.client.render.model.RoyalDraugrServantModel",
                "com.Polarice3.goety_cataclysm.client.render.model.StormSerpentModel",
                "com.Polarice3.goety_cataclysm.client.render.model.SymbioctoServantModel",
                "com.Polarice3.goety_cataclysm.client.render.model.UrchinkinServantModel"
        };

        return MixinModule.forMod("goety_cataclysm", "goetycataclysm", "Goety Cataclysm", "goety_cataclysm")
                .anchors("com.Polarice3.goety_cataclysm.GoetyCataclysm", witherMissile)
                .mixin("GoetyCataclysmEnderSkullRendererMixin", "stannum.goetyCataclysmSkullCache", p ->
                        p.hasField(enderSkullRenderer, "TEXTURE", "Lnet/minecraft/resources/ResourceLocation;")
                                && p.hasMethod(enderSkullRenderer, "renderSkull", renderSkullDesc)
                                && p.hasMethod(enderSkullRenderer, "renderItemSkull", renderItemSkullDesc)
                                && p.hasClass("com.Polarice3.Goety.client.render.model.RedstoneGolemSkullModel")
                                && p.hasField("com.Polarice3.Goety.client.render.block.ModBlockLayer",
                                "REDSTONE_GOLEM_SKULL", "Lnet/minecraft/client/model/geom/ModelLayerLocation;"))
                .mixin("GoetyCataclysmNmHeadRendererMixin", "stannum.goetyCataclysmSkullCache", p ->
                        p.hasField(nmHeadRenderer, "ORIGINAL", "Lnet/minecraft/resources/ResourceLocation;")
                                && p.hasMethod(nmHeadRenderer, "renderSkull", renderSkullDesc)
                                && p.hasMethod(nmHeadRenderer, "renderItemSkull", renderItemSkullDesc)
                                && p.hasMethod(nmHeadModel, "<init>", "(Lnet/minecraft/client/model/geom/ModelPart;)V")
                                && p.hasField(gcBlockLayer, "NM_HEAD",
                                "Lnet/minecraft/client/model/geom/ModelLayerLocation;"))
                .mixin("GoetyCataclysmWitherMissileMixin", "stannum.goetyCataclysmWitherMissile", p ->
                        p.hasField(witherMissile, "finalTarget", "Lnet/minecraft/world/entity/Entity;")
                                && p.hasField(witherMissile, "targetId", "Ljava/util/UUID;")
                                && p.hasMethod(witherMissile, "m_8119_", "()V")
                                && p.hasMethod(witherMissile, "m_5603_", "(Lnet/minecraft/world/entity/Entity;)Z"))
                .mixin("GoetyCataclysmModelPoseResetMixin", "stannum.fastModelPartReset", p -> {
                    String part = "net/minecraft/client/model/geom/ModelPart";
                    String stream = "()Ljava/util/stream/Stream;";
                    for (String model : hierarchicalModels) {
                        String method = p.hasMethod(model, "setupAnim", null) ? "setupAnim" : "m_6973_";
                        // 1.6.4's FlareBomb has no traversal. The optional redirect is a no-op there.
                        if (model.endsWith(".FlareBombModel") && method.equals("setupAnim")
                                && !p.methodCalls(model, method, null, part, "m_171331_", stream)) {
                            continue;
                        }
                        if (!p.methodCallsOnce(model, method, null, part, "m_171331_", stream)
                                || !ModelPoseResetPatcher.matches(p, model)) {
                            return false;
                        }
                    }
                    return true;
                })
                .group(List.of("GoetyCataclysmGolemTypesMixin", "GoetyCataclysmEventsUnloadMixin"),
                        "stannum.goetyCataclysmGolemTypes", p ->
                                p.hasField(golemTypes, "NEW_GOLEM_TYPES", "Ljava/util/List;")
                                        && p.hasMethod(golemTypes, "addGolems", "()V")
                                        && p.hasMethod(gcEvents, "worldUnload",
                                        "(Lnet/minecraftforge/event/level/LevelEvent$Unload;)V"))
                .mixin("GoetyCataclysmMonstrosityPacketMixin", "stannum.goetyCataclysmMonstrosityPackets", p ->
                        p.hasMethod(monstrosity, "m_8119_", "()V")
                                && p.hasMethod(monstrosity, "m_7822_", "(B)V"))
                .mixin("GoetyCataclysmAbyssOrbMixin", "stannum.goetyCataclysmProjectileScans", p ->
                        p.hasField(abyssOrb, "finalTarget", "Lnet/minecraft/world/entity/Entity;")
                                && p.hasField(abyssOrb, "targetId", "Ljava/util/UUID;")
                                && p.hasMethod(abyssOrb, "m_8119_", "()V"))
                .mixin("GoetyCataclysmStormSerpentMixin", "stannum.goetyCataclysmProjectileScans", p ->
                        p.hasField(stormSerpent, "finalTarget", "Lnet/minecraft/world/entity/Entity;")
                                && p.hasField(stormSerpent, "targetId", "Ljava/util/UUID;")
                                && p.hasMethod(stormSerpent, "m_8119_", "()V"))
                .mixin("GoetyCataclysmAbyssMarkMixin", "stannum.goetyCataclysmProjectileScans", p ->
                        p.hasField(abyssMark, "finalTarget", "Lnet/minecraft/world/entity/Entity;")
                                && p.hasField(abyssMark, "targetId", "Ljava/util/UUID;")
                                && p.hasMethod(abyssMark, "m_8119_", "()V")
                                && p.hasMethod(abyssMark, "getLifespan", "()I")
                                && p.hasMethod(abyssMark, "setLifespan", "(I)V"))
                .mixin("GoetyCataclysmLifespanSyncMixin", "stannum.goetyCataclysmLifespanSync", p ->
                        p.hasMethod(voidVortex, "getLifespan", "()I")
                                && p.hasMethod(voidVortex, "setLifespan", "(I)V")
                                && p.hasMethod(abyssPortal, "getLifespan", "()I")
                                && p.hasMethod(abyssPortal, "setLifespan", "(I)V"))
                .mixin("GoetyCataclysmDimensionalRiftMixin", "stannum.goetyCataclysmLifespanSync", p ->
                        p.hasMethod(dimensionalRift, "getLifespan", "()I")
                                && p.hasMethod(dimensionalRift, "setLifespan", "(I)V"))
                .build();
    }

    static MixinModule goetyDarGui() {
        String screen = "com.luoyanyuchen.goetydargui.ritual.client.DarkAltarScreen";
        String menu = "com.luoyanyuchen.goetydargui.ritual.DarkAltarMenu";
        String transferPacket = "com.luoyanyuchen.goetydargui.ritual.CDarkAltarRecipeTransferPacket";
        String rsHelper = "com.luoyanyuchen.goetydargui.ritual.RSHelper";

        return MixinModule.forMod("goetydargui", "goetydargui", "Goety Dark Altar GUI", "goetydargui")
                .anchors("com.luoyanyuchen.goetydargui.GoetyDarGui", menu)
                .mixin("GoetyDarGuiScreenBakeMixin", "stannum.goetyDarGuiBakedScreen", p ->
                        p.methodCallsOnce(screen, "m_7286_", "(Lnet/minecraft/client/gui/GuiGraphics;FII)V",
                                screen, "drawOuterFrame", "(Lnet/minecraft/client/gui/GuiGraphics;II)V")
                                && p.hasMethod(screen, "renderAltarItem",
                                "(Lnet/minecraft/client/gui/GuiGraphics;II)V")
                                && p.hasField(menu, "PEDESTAL_SLOT_POSITIONS", "[[I"))
                .group(List.of("GoetyDarGuiMenuPedestalsMixin", "GoetyDarGuiTransferPedestalsMixin"),
                        "stannum.goetyDarGuiPedestalLookup", p ->
                                p.hasMethod(menu, "findNearbyPedestals",
                                        "(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)Ljava/util/List;")
                                        && p.hasMethod(transferPacket, "findNearbyPedestals",
                                        "(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;)Ljava/util/List;")
                                        && p.hasField("com.Polarice3.Goety.common.ritual.Ritual", "PEDESTAL_RANGE", "I"))
                .mixin("GoetyDarGuiRsGridLookupMixin", "stannum.goetyDarGuiRsGridLookup", p ->
                        p.hasMethod(rsHelper, "findCreativeWirelessGrid",
                                "(Lnet/minecraft/world/entity/player/Player;)Lnet/minecraft/world/item/ItemStack;"))
                .build();
    }

    static MixinModule goetyFix() {
        String leakFixer = "com.example.goetyfix.PlayerLeakFixer";

        return MixinModule.forMod("goetyfix", "goetyfix", "Goety Apostle Fix", "goetyfix")
                .anchors("com.example.goetyfix.GoetyApostleFix", leakFixer)
                .mixin("GoetyFixPlayerLeakFilterMixin", "stannum.goetyFixClassFilter", p ->
                        p.hasMethod(leakFixer, "clearCasterField",
                                "(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/player/Player;)I")
                                && p.hasMethod(leakFixer, "clearCasterIfRemoved",
                                "(Lnet/minecraft/world/entity/Entity;)V"))
                .build();
    }
}
