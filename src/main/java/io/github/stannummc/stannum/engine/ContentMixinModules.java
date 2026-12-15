package io.github.stannummc.stannum.engine;

import io.github.stannummc.stannum.compat.BelatedGiftBladeContextPatcher;
import io.github.stannummc.stannum.compat.MineTreasureCleanup;
import io.github.stannummc.stannum.compat.PotsAndMimicsShapeCache;
import io.github.stannummc.stannum.compat.ShetiphianCollisionBytecodePatcher;
import io.github.stannummc.stannum.compat.SlashBladeCollisionBytecodePatcher;
import io.github.stannummc.stannum.natives.NativeKernels;
import org.objectweb.asm.Opcodes;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.variable;

final class ContentMixinModules {
    private ContentMixinModules() {}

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
                            && p.hasField(tracker, "f_8510_", entity)
                            && p.hasField(tracker, "f_8523_", "Ljava/util/List;")
                            && p.resolveMethod(tracker, "m_8533_", "()V", method -> {
                                var body = BytecodeInstructions.of(method);
                                return "m_8533_".equals(method.name) && body.matches(9, List.of(
                                        variable(Opcodes.ALOAD, 0),
                                        member(Opcodes.GETFIELD, tracker, "f_8513_", "Ljava/util/function/Consumer;"),
                                        node -> node instanceof org.objectweb.asm.tree.TypeInsnNode type
                                                && node.getOpcode() == Opcodes.NEW && packet.equals(type.desc),
                                        opcode(Opcodes.DUP), variable(Opcodes.ALOAD, 0),
                                        member(Opcodes.GETFIELD, tracker, "f_8510_", entity),
                                        member(Opcodes.INVOKESPECIAL, packet, "<init>", "(" + entity + ")V"),
                                        member(Opcodes.INVOKEINTERFACE, "java/util/function/Consumer", "accept",
                                                "(Ljava/lang/Object;)V")));
                            }) != null;
                })
                .mixin("MaidChessGeometryMixin", "stannum.maidChessGeometry", p -> {
                    String render = "(Lcom/mojang/blaze3d/vertex/PoseStack;"
                            + "Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V";
                    return p.methodCallsOnce("com.github.tartaricacid.touhoulittlemaid.client.model.CChessPiecesModel",
                            "renderToBuffer", render, Opcodes.INVOKEVIRTUAL,
                            "com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockPart", "render", render);
                })
                .mixin("MaidAnimationConstantsMixin", p ->
                        p.hasClass(doubleVal)
                                && p.hasMethod(parser, "getConstant",
                                "(D)Lcom/github/tartaricacid/touhoulittlemaid/geckolib3/core/molang/value/IValue;"))
                .mixin("MaidRawKeyframeMixin", p ->
                        p.hasClass(doubleVal)
                                && p.methodAllocates(keyframe, "getValue", null,
                                "com/github/tartaricacid/touhoulittlemaid/geckolib3/core/molang/value/DoubleValue"))
                .mixin("MaidBedrockPartArenaMixin", MaidBedrockArenaPatcher.PROPERTY,
                        p -> NativeKernels.hasBundledNativeLibrary() && MaidBedrockArenaPatcher.matches(p))
                .build();
    }

    static MixinModule butchery() {
        String butcherOld = "net.mcreator.butcher.recipes.brewing.MagicWishboneRecipeBrewingRecipe";
        String butcherNew = "net.mcreator.butchery.recipes.brewing.MagicWishboneRecipeBrewingRecipe";

        return MixinModule.forMod("butchery", "butchery", "Butchery", "butcher", "butchery")
                .aliasProperty("stannum.module.mod_compat")
                .anchors(butcherOld, butcherNew)
                .mixin("WishboneBrewingMixin", p ->
                        (p.hasMethod(butcherOld, "isInput", "(Lnet/minecraft/world/item/ItemStack;)Z")
                                && p.hasMethod(butcherOld, "isIngredient", "(Lnet/minecraft/world/item/ItemStack;)Z"))
                                || (p.hasMethod(butcherNew, "isInput", "(Lnet/minecraft/world/item/ItemStack;)Z")
                                && p.hasMethod(butcherNew, "isIngredient", "(Lnet/minecraft/world/item/ItemStack;)Z")))
                .build();
    }

    static MixinModule ironsSpellbooks() {
        String cauldronMaker = "io.redspace.ironsspellbooks.jei.AlchemistCauldronRecipeMaker";
        String jeiRecipe = "io.redspace.ironsspellbooks.jei.AlchemistCauldronJeiRecipe";

        return MixinModule.forMod("irons_spellbooks", "ironsspellbooks",
                        "Iron's Spells 'n Spellbooks", "irons_spellbooks")
                .aliasProperty("stannum.module.mod_compat")
                .anchors(cauldronMaker, "io.redspace.ironsspellbooks.IronsSpellbooks")
                .mixin("CauldronRecipeLookupMixin", p ->
                        p.hasClass("io.redspace.ironsspellbooks.block.alchemist_cauldron.AlchemistCauldronRecipeRegistry")
                                && p.hasClass("io.redspace.ironsspellbooks.block.alchemist_cauldron.CauldronPlatformHelper")
                                && p.hasClass("io.redspace.ironsspellbooks.config.ServerConfigs")
                                && p.hasMethod(cauldronMaker, "isIngredient",
                                "(Lnet/minecraft/world/item/ItemStack;)Z")
                                && p.hasMethod(cauldronMaker, "lambda$getCustomRecipes$2",
                                "(Lnet/minecraft/world/item/ItemStack;"
                                        + "Lio/redspace/ironsspellbooks/block/alchemist_cauldron/AlchemistCauldronRecipe;)"
                                        + "Lio/redspace/ironsspellbooks/jei/AlchemistCauldronJeiRecipe;")
                                && p.hasMethod(cauldronMaker, "getCustomRecipes",
                                "(Lmezz/jei/api/recipe/vanilla/IVanillaRecipeFactory;"
                                        + "Lmezz/jei/api/runtime/IIngredientManager;)Ljava/util/stream/Stream;")
                                && p.hasMethod(cauldronMaker, "getPotionRecipes",
                                "(Lmezz/jei/api/recipe/vanilla/IVanillaRecipeFactory;"
                                        + "Lmezz/jei/api/runtime/IIngredientManager;)Ljava/util/stream/Stream;"))
                .mixin("CauldronRecipeLookupModernMixin", p ->
                        p.hasField("io.redspace.ironsspellbooks.config.ServerConfigs", "ALLOW_CAULDRON_BREWING",
                                "Lnet/minecraftforge/common/ForgeConfigSpec$ConfigValue;")
                                && p.hasMethod("io.redspace.ironsspellbooks.api.backwards_compat.FluidHelper",
                                "createItemStack",
                                "(Lnet/minecraft/world/item/Item;Lnet/minecraft/core/Holder;)Lnet/minecraft/world/item/ItemStack;")
                                && p.hasMethod("io.redspace.ironsspellbooks.fluids.PotionFluid", "from",
                                "(Lnet/minecraft/world/item/ItemStack;)Lnet/minecraftforge/fluids/FluidStack;")
                                && p.hasMethod(jeiRecipe, "<init>",
                                "(Lnet/minecraft/world/item/crafting/Ingredient;"
                                        + "Lnet/minecraftforge/fluids/FluidStack;"
                                        + "Ljava/util/List;"
                                        + "Lnet/minecraft/world/item/ItemStack;)V")
                                && p.hasMethod(cauldronMaker, "getBrewingReagents", "()Ljava/util/stream/Stream;")
                                && p.hasMethod(cauldronMaker, "getPotionRecipes",
                                "(Lmezz/jei/api/recipe/vanilla/IVanillaRecipeFactory;"
                                        + "Lio/redspace/ironsspellbooks/jei/JeiPlugin$ItemFinder;)Ljava/util/stream/Stream;"))
                .build();
    }

    static MixinModule mru() {
        String mruApi = "dev.imb11.mru.API";

        return MixinModule.forMod("mru", "mru", "Mineblock's Repeated Utilities", "mru")
                .aliasProperty("stannum.module.mod_compat")
                .anchors(mruApi)
                .mixin("SoundsSupporterTimeoutMixin", p ->
                        p.methodCalls(mruApi, "get",
                                "(Ljava/lang/String;)Lcom/google/gson/JsonElement;",
                                "org/apache/commons/io/IOUtils", "toString",
                                "(Ljava/net/URL;Ljava/nio/charset/Charset;)Ljava/lang/String;"))
                .build();
    }

    static MixinModule timeSlow() {
        String timeSlow = "net.wzz.time_slow.event.ClientTimeInterpolator";

        return MixinModule.forMod("time_slow", "timeslow", "Guardian Time Slow", "time_slow")
                .aliasProperty("stannum.module.mod_compat")
                .anchors(timeSlow)
                .mixin("ClientTimeMultiplierMixin", p ->
                        p.methodCalls(timeSlow, "getTimeMultiplier", null,
                                "java/lang/Float", "valueOf", "(F)Ljava/lang/Float;")
                                || p.methodCalls(timeSlow, "getInterpolatedDayTime", null,
                                "java/lang/Float", "valueOf", "(F)Ljava/lang/Float;"))
                .build();
    }

    static MixinModule refinedStorage() {
        String rsEntity = "com.refinedmods.refinedstorage.blockentity.DiskDriveBlockEntity";
        String rsModel = "com.refinedmods.refinedstorage.render.model.baked.DiskDriveBakedModel";
        String rsKey = "com.refinedmods.refinedstorage.render.model.baked.DiskDriveBakedModel$CacheKey";

        return MixinModule.forMod("refinedstorage", "refinedstorage", "Refined Storage", "refinedstorage")
                .aliasProperty("stannum.module.mod_compat")
                .anchors(rsModel, rsEntity)
                .group(List.of("RefinedStorageDiskStateMixin", "RefinedStorageDriveModelMixin",
                                "RefinedStorageModelKeyMixin"), p ->
                        p.hasMethod(rsEntity, "getModelData", null)
                                && (p.hasField(rsModel, "cache", "Lcom/google/common/cache/LoadingCache;")
                                || p.hasField(rsModel, "CACHE", "Lcom/google/common/cache/LoadingCache;"))
                                && p.hasMethod(rsModel, "getQuads", null)
                                && p.hasField(rsKey, "state", "Lnet/minecraft/world/level/block/state/BlockState;")
                                && p.hasField(rsKey, "side", "Lnet/minecraft/core/Direction;")
                                && (p.hasField(rsKey, "diskState",
                                "[Lcom/refinedmods/refinedstorage/apiimpl/network/node/DiskState;")
                                || p.hasField(rsKey, "disks", "[Lnet/minecraft/world/item/ItemStack;"))
                                && p.hasField(rsKey, "random", "Lnet/minecraft/util/RandomSource;")
                                && p.hasMethod(rsKey, "equals", "(Ljava/lang/Object;)Z")
                                && p.hasMethod(rsKey, "hashCode", "()I"))
                .build();
    }

    static MixinModule potsAndMimics() {
        return MixinModule.forMod("pots_and_mimics", "potsandmimics",
                        "Realm RPG: Pots & Mimics", "pots_and_mimics")
                .aliasProperty("stannum.module.mod_compat")
                .anchors(PotsAndMimicsShapeCache.TREASURE_POT,
                        PotsAndMimicsShapeCache.DECORATIVE_POT,
                        "net.mcreator.potsandmimics.PotsAndMimicsMod")
                .mixin("PotsAndMimicsShapeMixin", "stannum.potsAndMimicsShapeCache",
                        PotsAndMimicsShapeCache::isCompatible)
                .build();
    }

    static MixinModule slashBlade() {
        String listing = "cn.mmf.slashblade_addon.VillagerSlashBladeListing";
        String trade = "(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/util/RandomSource;)"
                + "Lnet/minecraft/world/item/trading/MerchantOffer;";
        return MixinModule.forMod("slashblade", "slashblade", "Slash Blade:Resharped", "slashblade")
                .aliasProperty("stannum.module.mod_compat")
                .anchors("mods.flammpfeil.slashblade.SlashBlade",
                        "mods.flammpfeil.slashblade.item.ItemSlashBlade",
                        SlashBladeCollisionBytecodePatcher.SLASHBLADE_MIXIN_CLASS)
                .mixin("SlashBladeCollisionHookMixin", "stannum.slashBladeFastCollision",
                        SlashBladeCollisionBytecodePatcher::isCompatible)
                .mixin("SlashBladeTradePreviewMixin", "stannum.slashBladeTradePreview", p ->
                        p.findMod("slashblade_addon") != null && p.findMod("jeresources") != null
                                && p.methodCallsOnce(listing, "m_213663_", trade, Opcodes.INVOKEVIRTUAL,
                                "net.minecraft.world.entity.Entity", "m_9236_", "()Lnet/minecraft/world/level/Level;")
                                && p.methodCallsOnce("jeresources.collection.TradeList", "addMerchantRecipe",
                                "(Lnet/minecraft/world/item/trading/MerchantOffers;"
                                        + "Lnet/minecraft/world/entity/npc/VillagerTrades$ItemListing;"
                                        + "Lnet/minecraft/util/RandomSource;)V", Opcodes.INVOKEINTERFACE,
                                "net.minecraft.world.entity.npc.VillagerTrades$ItemListing", "m_213663_", trade))
                .build();
    }

    static MixinModule shetiphianCore() {
        return MixinModule.forMod("shetiphiancore", "shetiphiancore", "ShetiPhian-Core", "shetiphiancore")
                .aliasProperty("stannum.module.mod_compat")
                .anchors("shetiphian.core.ShetiPhianCore",
                        "shetiphian.core.Configuration",
                        ShetiphianCollisionBytecodePatcher.SPC_MIXIN_CLASS)
                .mixin("ShetiphianCollisionHookMixin", "stannum.shetiphianFastCollision",
                        ShetiphianCollisionBytecodePatcher::isCompatible)
                .build();
    }

    static MixinModule relics() {
        String relicsProvider = "it.hurts.sskirillss.relics.capability.entries.IRelicsCapability$RelicsCapabilityProvider";
        String relicsCapItf = "Lit/hurts/sskirillss/relics/capability/entries/IRelicsCapability;";
        String relicsRegistry = "it.hurts.sskirillss.relics.init.CapabilityRegistry";
        String relicsEntityMixin = "it.hurts.sskirillss.relics.mixin.EntityMixin";
        String relicsItemRegistry = "it.hurts.sskirillss.relics.init.ItemRegistry";
        String fluidDesc = "(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;";

        return MixinModule.forMod("relics", "relics", "Relics", "relics")
                .aliasProperty("stannum.module.mod_compat")
                .anchors("it.hurts.sskirillss.relics.Relics", relicsProvider, relicsEntityMixin)
                .mixin("RelicsCapProviderMixin", "stannum.relicsFastCapabilities", p ->
                        p.hasField(relicsRegistry, "DATA", "Lnet/minecraftforge/common/capabilities/Capability;")
                                && p.hasField(relicsProvider, "backend", relicsCapItf)
                                && p.hasMethod(relicsProvider, "getCapability",
                                "(Lnet/minecraftforge/common/capabilities/Capability;Lnet/minecraft/core/Direction;)"
                                        + "Lnet/minecraftforge/common/util/LazyOptional;"))
                .mixin("RelicsFluidCollisionMixin", "stannum.relicsFastFluid", p ->
                        (p.findMod("curios") != null
                                || p.hasClass("top.theillusivec4.curios.api.CuriosApi"))
                                && p.hasClass("net.minecraft.world.entity.Entity")
                                && p.hasMethod(relicsEntityMixin, "fluidCollision", fluidDesc)
                                && p.methodCalls(relicsEntityMixin, "fluidCollision", fluidDesc,
                                "net/minecraftforge/eventbus/api/IEventBus", "post",
                                "(Lnet/minecraftforge/eventbus/api/Event;)Z")
                                && p.methodAllocates(relicsEntityMixin, "fluidCollision", fluidDesc,
                                "it/hurts/sskirillss/relics/api/events/common/FluidCollisionEvent")
                                && p.methodHasIntConstant(relicsEntityMixin, "fluidCollision", fluidDesc, 12)
                                && p.hasField(relicsItemRegistry, "AQUA_WALKER",
                                "Lnet/minecraftforge/registries/RegistryObject;")
                                && p.hasField(relicsItemRegistry, "MAGMA_WALKER",
                                "Lnet/minecraftforge/registries/RegistryObject;"))
                .build();
    }

    static MixinModule flib() {
        return MixinModule.forMod("flib", "flib", "FLib", "flib")
                .anchors(RedundantCapabilityInitPatcher.ITEM_ENERGY, RedundantCapabilityInitPatcher.STORED_ENERGY)
                .serverGroup(List.of("ItemCapabilityInitMixin"), "stannum.flibCapabilityInit",
                        RedundantCapabilityInitPatcher::matches)
                .build();
    }

    static MixinModule polymorph() {
        return MixinModule.forMod("polymorph", "polymorph", "Polymorph", "polymorph")
                .anchors(RecipeListenerTickPatcher.TARGET)
                .serverGroup(List.of("RecipeListenerTickMixin"), "stannum.polymorphRecipeTick",
                        RecipeListenerTickPatcher::matches)
                .build();
    }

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
                        p -> p.hasMethod(manager, "m_118513_", "(" + location + ")V")
                                && p.methodCallsOnce(renderer, "addCanvas", "(Ljava/lang/String;" + canvas + ")V",
                                        Opcodes.INVOKEINTERFACE, "java/util/Map", "remove", "(Ljava/lang/Object;)Ljava/lang/Object;")
                                && p.methodCallsOnce(renderer + "$Instance", "<init>",
                                        "(L" + renderer.replace('.', '/') + ";Ljava/lang/String;II"
                                                + "Lme/dantaeusb/zetter/storage/AbstractCanvasData$Resolution;)V",
                                        Opcodes.INVOKEVIRTUAL, manager, "m_118490_", "(Ljava/lang/String;L"
                                                + texture.replace('.', '/') + ";)" + location)
                                && p.methodCallsOnce(renderer + "$Instance", "close", "()V",
                                        Opcodes.INVOKEVIRTUAL, texture, "close", "()V"))
                .build();
    }

    static MixinModule spiceOfLife() {
        return MixinModule.forMod("solcarrot", "solcarrot", "Spice of Life: Carrot Edition", "solcarrot")
                .anchors(FoodGlobPatcher.TARGET)
                .serverGroup(List.of("FoodGlobMixin"), "stannum.foodGlobCache", FoodGlobPatcher::matches)
                .build();
    }

    static MixinModule cerbonsApi() {
        return MixinModule.forMod("cerbons_api", "cerbons", "Cerbons API", "cerbons_api")
                .anchors(AabbCornerPatcher.TARGET)
                .serverGroup(List.of("OrientedBoxVerticesMixin"), "stannum.cerbonsCollisionCorners",
                        AabbCornerPatcher::matches)
                .build();
    }

    static MixinModule pathfinder() {
        return MixinModule.forMod("pathfinder", "pathfinder", "Pathfinder", "pathfinder")
                .anchors(PathfinderFallbackPatcher.TARGET)
                .serverGroup(List.of("PathfinderVariablesMixin"), "stannum.pathfinderLazyVariables",
                        PathfinderFallbackPatcher::matches)
                .build();
    }

    static MixinModule mineTreasure() {
        String barrel = "net.minecraft.world.level.block.BarrelBlock";
        String lootrBarrel = MineTreasureCleanup.LOOTR_BARREL_CLASS_NAME;
        String onRemove = "(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;"
                + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Z)V";
        return MixinModule.forMod("minetreasure", "minetreasure", "Mine Treasure", "mr_mine_treasure")
                .serverGroup(List.of("MineTreasureBarrelRemoveMixin"),
                        MineTreasureCleanup.PROPERTY,
                        probe -> probe.hasMethod(barrel, "m_6810_", onRemove))
                .serverGroup(List.of("MineTreasureLootrBarrelRemoveMixin"),
                        MineTreasureCleanup.PROPERTY,
                        probe -> probe.hasMethod(lootrBarrel, "m_6810_", onRemove)
                                && !probe.methodCalls(lootrBarrel, "m_6810_", onRemove,
                                "net/minecraft/world/level/block/BarrelBlock", "m_6810_", onRemove))
                .build();
    }

    static MixinModule aBelatedGift() {
        return MixinModule.forMod("a_belated_gift", "abelatedgift", "A Belated Gift", "a_belated_gift")
                .anchors(BelatedGiftBladeContextPatcher.TARGET)
                .mixin("BladeRenderContextMixin", BelatedGiftBladeContextPatcher.PROPERTY,
                        BelatedGiftBladeContextPatcher::matches)
                .build();
    }
}
