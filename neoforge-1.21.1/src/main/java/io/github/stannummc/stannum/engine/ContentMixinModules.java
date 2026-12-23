package io.github.stannummc.stannum.engine;

import io.github.stannummc.stannum.compat.BelatedGiftBladeContextPatcher;
import org.objectweb.asm.Opcodes;

import io.github.stannummc.stannum.compat.SlashBladeCollisionBytecodePatcher;
import io.github.stannummc.stannum.compat.ShetiphianCollisionBytecodePatcher;
import java.util.List;

import static io.github.stannummc.stannum.engine.MixinModules.matchesBody;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.variable;

final class ContentMixinModules {
    private ContentMixinModules() {}

    static MixinModule ironFurnaces() {
        return MixinModule.forMod("ironfurnaces", "ironfurnaces", "Iron Furnaces", "ironfurnaces")
                .anchors(RainbowFurnacePatcher.TARGET)
                .serverGroup(List.of("RainbowFurnaceTickMixin"), "stannum.ironFurnacesLoadedLinks",
                        RainbowFurnacePatcher::matches)
                .build();
    }

    static MixinModule zetter() {
        String renderer = "me.dantaeusb.zetter.client.renderer.CanvasRenderer";
        String manager = "net.minecraft.client.renderer.texture.TextureManager";
        String texture = "net.minecraft.client.renderer.texture.DynamicTexture";
        String location = "Lnet/minecraft/resources/ResourceLocation;";
        String canvas = "Lme/dantaeusb/zetter/storage/AbstractCanvasData;";
        return MixinModule.forMod("zetter", "zetter", "Zetter", "zetter")
                .anchors(renderer, renderer + "$Instance")
                .group(List.of("CanvasRendererCloseMixin", "CanvasTextureReleaseMixin"), "stannum.zetterTextureLifecycle",
                        p -> p.hasMethod(manager, "release", "(" + location + ")V")
                                && p.methodCallsOnce(renderer, "addCanvas", "(Ljava/lang/String;" + canvas + ")V",
                                        Opcodes.INVOKEINTERFACE, "java/util/Map", "remove", "(Ljava/lang/Object;)Ljava/lang/Object;")
                                && p.methodCallsOnce(renderer + "$Instance", "<init>",
                                        "(L" + renderer.replace('.', '/') + ";Ljava/lang/String;II"
                                                + "Lme/dantaeusb/zetter/storage/AbstractCanvasData$Resolution;)V",
                                        Opcodes.INVOKEVIRTUAL, manager, "register", "(Ljava/lang/String;L"
                                                + texture.replace('.', '/') + ";)" + location)
                                && p.methodCallsOnce(renderer + "$Instance", "close", "()V",
                                        Opcodes.INVOKEVIRTUAL, texture, "close", "()V"))
                .build();
    }

    static MixinModule aBelatedGift() {
        return MixinModule.forMod("a_belated_gift", "abelatedgift", "A Belated Gift", "a_belated_gift")
                .anchors(BelatedGiftBladeContextPatcher.TARGET)
                .mixin("BladeRenderContextMixin", BelatedGiftBladeContextPatcher.PROPERTY,
                        BelatedGiftBladeContextPatcher::matches)
                .build();
    }

    static MixinModule maid() {
        String parser = "com.github.tartaricacid.touhoulittlemaid.geckolib3.core.molang.MolangParser";
        String doubleVal = "com.github.tartaricacid.touhoulittlemaid.geckolib3.core.molang.value.DoubleValue";
        String keyframe = "com.github.tartaricacid.touhoulittlemaid.geckolib3.core.keyframe.bone.RawBoneKeyFrame";

        return MixinModule.forMod("touhou_little_maid", "maid", "Touhou Little Maid", "touhou_little_maid")
                .aliasProperty("stannum.module.maid")
                .anchors(parser, keyframe, "com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid")
                .serverGroup(List.of("MaidCarryPassengerSyncMixin"), "stannum.maidCarryPassengerSync", p -> {
                    String tracker = "net.minecraft.server.level.ServerEntity";
                    String entity = "Lnet/minecraft/world/entity/Entity;";
                    String packet = "net/minecraft/network/protocol/game/ClientboundSetPassengersPacket";
                    String maid = "com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid";
                    return p.hasClass(maid)
                            && p.hasMethod("com.github.tartaricacid.touhoulittlemaid.event.maid.SaddleMaidEvent",
                            "onInteract", "(Lcom/github/tartaricacid/touhoulittlemaid/api/event/InteractMaidEvent;)V")
                            && p.hasField(tracker, "entity", entity)
                            && p.hasField(tracker, "lastPassengers", "Ljava/util/List;")
                            && p.resolveMethod(tracker, "sendChanges", "()V", method -> {
                                var body = BytecodeInstructions.of(method);
                                return "sendChanges".equals(method.name) && body.matches(9, List.of(
                                        variable(Opcodes.ALOAD, 0),
                                        member(Opcodes.GETFIELD, tracker, "broadcast", "Ljava/util/function/Consumer;"),
                                        node -> node instanceof org.objectweb.asm.tree.TypeInsnNode type
                                                && node.getOpcode() == Opcodes.NEW && packet.equals(type.desc),
                                        opcode(Opcodes.DUP), variable(Opcodes.ALOAD, 0),
                                        member(Opcodes.GETFIELD, tracker, "entity", entity),
                                        member(Opcodes.INVOKESPECIAL, packet, "<init>", "(" + entity + ")V"),
                                        member(Opcodes.INVOKEINTERFACE, "java/util/function/Consumer", "accept",
                                                "(Ljava/lang/Object;)V")));
                            }) != null;
                })
                .mixin("MaidAnimationConstantsMixin", p ->
                        p.hasClass(doubleVal)
                                && p.hasMethod(parser, "getConstant",
                                "(D)Lcom/github/tartaricacid/touhoulittlemaid/geckolib3/core/molang/value/IValue;"))
                .mixin("MaidRawKeyframeMixin", p ->
                        p.hasClass(doubleVal)
                                && p.methodAllocates(keyframe, "getValue", null,
                                "com/github/tartaricacid/touhoulittlemaid/geckolib3/core/molang/value/DoubleValue"))
                .group(List.of("MaidBedrockPartArenaMixin"),
                        List.of("stannum.maidNativeArena", "stannum.nativeEntityArena", "stannum.native"), p ->
                        matchesBody(p, "com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockPart", "compile,render",
                                        "856e1983fe6e554314571f4f2ef16b9038778d525d58f2b0c3ed9e8e3adfd848")
                                && matchesBody(p, "com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockCubeBox", "compile,prepareVertices",
                                        "3c379816110855734790a9639fcb4dee20b1bf112919b5bd1c5e1fab38880a08")
                                && matchesBody(p, "com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockCubePerFace", "compile,prepareVertices",
                                        "87ae92689bc87189c9297455f234963d18567a07d37babf64bbf4ba81fb27595"))
                .group(List.of("MaidChessGeometryMixin"),
                        "stannum.maidChessGeometry", p ->
                        matchesBody(p, "com.github.tartaricacid.touhoulittlemaid.client.model.CChessPiecesModel", "renderToBuffer",
                                        "62b3828cbece4246f041ce034d204dd8f68641a75b27a6886a3e911e99736f49")
                                && matchesBody(p, "com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockPart", "compile,render",
                                        "856e1983fe6e554314571f4f2ef16b9038778d525d58f2b0c3ed9e8e3adfd848")
                                && matchesBody(p, "com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockCubeBox", "compile,prepareVertices",
                                        "3c379816110855734790a9639fcb4dee20b1bf112919b5bd1c5e1fab38880a08")
                                && matchesBody(p, "com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockCubePerFace", "compile,prepareVertices",
                                        "87ae92689bc87189c9297455f234963d18567a07d37babf64bbf4ba81fb27595"))
                .build();
    }

    static MixinModule butchery() {
        String recipe = "net.mcreator.butchery.recipe.brewing.MagicWishboneRecipeBrewingRecipe";
        String ingredient = "net.minecraft.world.item.crafting.Ingredient";
        String test = "(Lnet/minecraft/world/item/ItemStack;)Z";
        return MixinModule.forMod("butchery", "butchery", "Butchery", "butchery")
                .anchors(recipe)
                .mixin("WishboneBrewingMixin", "stannum.wishboneBrewing", p ->
                        p.methodReadsStaticField(recipe, "isInput", test,
                                "net/mcreator/butchery/init/ButcheryModItems", "WISHBONE",
                                "Lnet/neoforged/neoforge/registries/DeferredItem;")
                                && p.methodReadsStaticField(recipe, "isIngredient", test,
                                "net/minecraft/world/item/Items", "NETHER_STAR", "Lnet/minecraft/world/item/Item;")
                                && p.methodCallsOnce(recipe, "isInput", test, ingredient, "test", test)
                                && p.methodCallsOnce(recipe, "isIngredient", test, ingredient, "test", test))
                .build();
    }

    static MixinModule refinedStorage() {
        return MixinModule.forMod("refinedstorage", "refinedstorage", "Refined Storage", "refinedstorage")
                .aliasProperty("stannum.module.mod_compat")
                .anchors("com.refinedmods.refinedstorage.neoforge.storage.diskdrive.ForgeDiskDriveBlockEntity",
                        "com.refinedmods.refinedstorage.neoforge.storage.diskdrive.DiskDriveBakedModel")
                .group(List.of("RefinedStorageDriveModelMixin",
                        "RefinedStorageDiskStateMixin"),
                        "stannum.refinedStorageDiskModels", p ->
                        matchesBody(p, "com.refinedmods.refinedstorage.neoforge.storage.diskdrive.ForgeDiskDriveBlockEntity", "getModelData",
                                        "eae33e049136f2a0884c023f9d4d48ef4150506e30ed5b2e0f3f7fa73683cb22")
                                && matchesBody(p, "com.refinedmods.refinedstorage.neoforge.storage.diskdrive.DiskDriveBakedModel", "<init>,getQuads,getDiskQuads",
                                        "17a5c3de84bcc73ea4826168228988c41bd8122736308a067d90988aebf0bb38")
                                && matchesBody(p, "com.refinedmods.refinedstorage.neoforge.storage.diskdrive.DiskDriveBakedModel$CacheKey", "equals,hashCode",
                                        "109e296476e4445f22d4c6ca2d058979a224e59fb4110d48a9e8e9637a82d477"))
                .group(List.of("RefinedStorageModelKeyMixin"),
                        "stannum.refinedStorageDiskModels", p ->
                        matchesBody(p, "com.refinedmods.refinedstorage.neoforge.storage.diskdrive.DiskDriveBakedModel", "getDiskQuads,lambda$new$0,<init>",
                                        "9ee6d5ec828f97bcdcec2a38db989a13d0824ed6534b30789d2e53049825be82")
                                && matchesBody(p, "com.refinedmods.refinedstorage.neoforge.storage.diskdrive.DiskDriveBakedModel$CacheKey", "equals,hashCode",
                                        "109e296476e4445f22d4c6ca2d058979a224e59fb4110d48a9e8e9637a82d477")
                                && matchesBody(p, "com.refinedmods.refinedstorage.common.storage.Disk", "item,state",
                                        "151f953a9a02c186459e909a948c111b5a2050500e56b191c60511627250f19b"))
                .build();
    }

    static MixinModule meteorShower() {
        return MixinModule.forMod("meteor_shower", "meteorshower", "Meteor Shower", "meteor_shower")
                .anchors("net.exmo.meteor_shower.content.provider.FallenStarEntityTrailProvider")
                .group(List.of("MeteorTrailRenderType",
                        "FallenStarTrailMixin"),
                        "stannum.meteorShowerFastTrail", p ->
                        matchesBody(p, "net.exmo.meteor_shower.content.provider.FallenStarEntityTrailProvider", "renderTrail,getTrailScale,getTrailWidthPower,getTrailFaces,lerpArgb,putVertex",
                                        "30d6e12cd93737127c7355ac529eec849c61eb2d55c765cafbb964ab56840f35")
                                && matchesBody(p, "it.hurts.octostudios.octolib.util.TesselatorUtils", "<clinit>",
                                        "f03ea3b0654e7e1485b5a9a71d9fabf95f146c5fefded00f44499ec6e9ee921d")
                                && matchesBody(p, "it.hurts.octostudios.octolib.util.VectorUtils", "rotate,<clinit>",
                                        "e944a46904d01c1b8c7e86baa9013c7436709c3f7db1bb0eb75c49737cbf1b94"))
                .group(List.of("OctoLevelRenderEventsMixin",
                        "MeteorFrustumAccess"),
                        "stannum.meteorShowerFastTrail", p ->
                        p.hasMethod("net.minecraft.client.renderer.culling.Frustum", "cubeInFrustum", "(DDDDDD)Z")
                                && matchesBody(p, "it.hurts.octostudios.octolib.event.LevelRenderEvents", "renderLevelRender",
                                        "83c01a7693666021ce7b71d0d1a356e8f55a0a90ab20ed0160675762a10ab833"))
                .group(List.of("MeteorParticleEngineHookMixin"),
                        "stannum.meteorShowerFastTrail", p ->
                        matchesBody(p, "it.hurts.octostudios.octolib.mixin.ParticleEngineMixin", "injectTrail",
                                        "9fbf43682065b16dfe4f0841f8b0400e7f7a88359fe7ab1f37d4e84f0b4ffd86")
                                && matchesBody(p, "it.hurts.octostudios.octolib.module.particle.trail.ParticleTrailRegistry", "getTrailProvider,<clinit>",
                                        "2e91885f45fc5ce6a5bc50685e0a3a6d45bcbc81da00411d3222806d514dc3cd"))
                .build();
    }

    static MixinModule slashBlade() {
        return MixinModule.forMod("slashblade", "slashblade", "SlashBlade", "slashblade")
                .anchors("mods.flammpfeil.slashblade.mixin.MixinBlockBehaviour")
                .mixin("SlashBladeCollisionHookMixin", SlashBladeCollisionBytecodePatcher.PROPERTY,
                        SlashBladeCollisionBytecodePatcher::isCompatible)
                .build();
    }

    static MixinModule shetiphian() {
        return MixinModule.forMod("shetiphiancore", "shetiphiancore", "Shetiphian", "shetiphiancore")
                .anchors("shetiphian.core.mixins.SPC_CarpetPassthrough")
                .mixin("ShetiphianCollisionHookMixin", ShetiphianCollisionBytecodePatcher.PROPERTY,
                        ShetiphianCollisionBytecodePatcher::isCompatible)
                .build();
    }

    static MixinModule lrTactical() {
        return MixinModule.forMod("lrtactical", "lrtactical", "LR Tactical", "lrtactical")
                .anchors("me.xjqsh.lrtactical.capability.CombatProperties")
                .serverGroup(List.of("LRTacticalCapProvidersMixin"),
                        "stannum.lrTacticalFastCapabilities", p ->
                        matchesBody(p, "me.xjqsh.lrtactical.capability.CombatProperties", "get,<init>",
                                        "23e2625c19af8191933ef1408f2ed836bed049f5a479a9128d17f6dc873d7994"))
                .build();
    }

    static MixinModule flib() {
        return MixinModule.forMod("flib", "flib", "FLib", "flib")
                .anchors("com.lothrazar.library.cap.item.EnergyCapabilityItemStack")
                .serverGroup(List.of("ItemCapabilityInitMixin"),
                        "stannum.flibFastItemCapabilities", p ->
                        matchesBody(p, "com.lothrazar.library.cap.item.EnergyCapabilityItemStack", "getEnergyStored",
                                        "ff2c27876c9a432a820732329bfd3df300c7fdad74c96d2a2c6ccd3f46e35d46"))
                .build();
    }

    static MixinModule ironsCauldron() {
        return MixinModule.forMod("irons_spellbooks", "ironsspellbooks", "Iron's Spells and Spellbooks", "irons_spellbooks")
                .anchors("io.redspace.ironsspellbooks.jei.AlchemistCauldronRecipeMaker")
                .group(List.of("CauldronRecipeLookupModernMixin"),
                        "stannum.ironsFastCauldronRecipes", p ->
                        p.hasClass("mezz.jei.api.recipe.vanilla.IVanillaRecipeFactory")
                                && matchesBody(p, "io.redspace.ironsspellbooks.jei.AlchemistCauldronRecipeMaker", "getRecipes,getPotionRecipes,getBrewingReagents,lambda$getPotionRecipes$5",
                                        "63061121b3755286792932c31d10246585290516adef3ebab83534808747b0ed"))
                .build();
    }

    static MixinModule mineTreasure() {
        String remove = "(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;"
                + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Z)V";
        return MixinModule.forMod("mr_mine_treasure", "minetreasure", "Mine Treasure", "mr_mine_treasure")
                .serverGroup(List.of("MineTreasureBarrelRemoveMixin"), "stannum.mineTreasureCleanup", p ->
                        p.hasMethod("net.minecraft.world.level.block.BarrelBlock", "onRemove", remove))
                .serverGroup(List.of("MineTreasureLootrBarrelRemoveMixin"), "stannum.mineTreasureCleanup", p ->
                        p.findMod("lootr") != null
                                && p.hasMethod("noobanidus.mods.lootr.common.block.LootrBarrelBlock", "onRemove", remove))
                .build();
    }

    static MixinModule relics() {
        return MixinModule.forMod("relics", "relics", "Relics", "relics")
                .anchors("it.hurts.sskirillss.relics.mixin.BlockStateMixin")
                .group(List.of("RelicsFluidCollisionMixin"),
                        "stannum.relicsFastFluid", p ->
                        p.hasMethod("net.minecraft.world.level.block.state.BlockBehaviour$BlockStateBase", "getCollisionShape", SlashBladeCollisionBytecodePatcher.STATE_BASE_SHAPE_DESC)
                                && matchesBody(p, "it.hurts.sskirillss.relics.mixin.BlockStateMixin", "getFluidCollisionShape",
                                        "35f976e600bc14dd9eb0ff3167656551041d9986a6c518fa26ff868436b4d4e7"))
                .build();
    }
}
