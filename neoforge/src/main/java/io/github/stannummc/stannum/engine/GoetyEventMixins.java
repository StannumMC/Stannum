package io.github.stannummc.stannum.engine;

import java.util.List;
import static io.github.stannummc.stannum.engine.MixinModules.matchesBody;

final class GoetyEventMixins {
    private GoetyEventMixins() {}

    static void register(MixinModule.Builder module) {
        String goetyCapProp = "stannum.goetyFastCapabilities";
        String goetyEventProp = "stannum.goetyFastEvents";
        String goetyBlockProp = "stannum.goetyFastBlockEntities";
        String goetyRitualProp = "stannum.goetyFastRituals";
        String focusCooldown = "com.Polarice3.Goety.common.capabilities.soulenergy.FocusCooldown";
        String itemHelper = "com.Polarice3.Goety.utils.ItemHelper";
        String brewCauldron = "com.Polarice3.Goety.common.blocks.entities.BrewCauldronBlockEntity";
        String darkAltar = "com.Polarice3.Goety.common.blocks.entities.DarkAltarBlockEntity";
        String necroBrazier = "com.Polarice3.Goety.common.blocks.entities.NecroBrazierBlockEntity";
        String windBlower = "com.Polarice3.Goety.common.blocks.entities.WindBlowerBlockEntity";
        String blockFinder = "com.Polarice3.Goety.utils.BlockFinder";
        String ritual = "com.Polarice3.Goety.common.ritual.Ritual";
        String ritualChecker = "com.Polarice3.Goety.common.ritual.RitualChecker";
        String ritualReq = "com.Polarice3.Goety.common.ritual.RitualRequirements";
        String barracks = "com.Polarice3.Goety.common.blocks.entities.BarracksBlockEntity";
        String illagerServant = "com.Polarice3.Goety.common.entities.ally.illager.AbstractIllagerServant";
        String neollager = "com.Polarice3.Goety.common.entities.ally.illager.Neollager";
        String gravestone = "com.Polarice3.Goety.common.blocks.entities.GravestoneBlockEntity";
        String spiderNest = "com.Polarice3.Goety.common.blocks.entities.SpiderNestBlockEntity";
        String blazingCage = "com.Polarice3.Goety.common.blocks.entities.BlazingCageBlockEntity";
        String ossuary = "com.Polarice3.Goety.common.blocks.entities.OssuaryBlockEntity";
        String trainingBe = "com.Polarice3.Goety.common.blocks.entities.TrainingBlockEntity";

        module.mixin("GoetyCooldownSpecificMixin", goetyCapProp, p ->
                        p.hasField(focusCooldown, "cooldownsSpecific", "Ljava/util/Map;")
                                && p.hasMethod(focusCooldown, "isOnSpecificCooldown", "(Lnet/minecraft/world/item/ItemStack;)Z")
                                && p.hasMethod(focusCooldown, "getSpecificCooldownPercent", "(Lnet/minecraft/world/item/ItemStack;)F"))
                .mixin("GoetyItemRepairTickMixin", goetyEventProp, p ->
                        p.hasMethod(itemHelper, "repairTick",
                                "(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/Entity;Z)V")
                                && p.methodHasIntConstant(itemHelper, "repairTick",
                                "(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/Entity;Z)V", 20))
                .mixin("GoetyBlockBrewCauldronMixin", goetyBlockProp, p ->
                        p.hasField(brewCauldron, "candlestickBlockEntityList", "Ljava/util/List;")
                                && p.hasField(brewCauldron, "mode",
                                "Lcom/Polarice3/Goety/common/blocks/entities/BrewCauldronBlockEntity$Mode;")
                                && p.hasField(brewCauldron, "isBrewing", "Z")
                                && p.hasField(brewCauldron, "liquidColor", "I")
                                && p.hasField(brewCauldron, "capacity", "I")
                                && p.hasField(brewCauldron, "capacityUsed", "I")
                                && p.hasField(brewCauldron, "duration", "I")
                                && p.hasField(brewCauldron, "amplifier", "I")
                                && p.hasField(brewCauldron, "aoe", "I")
                                && p.hasField(brewCauldron, "heatTime", "I")
                                && p.hasField(brewCauldron, "totalCost", "I")
                                && p.hasField(brewCauldron, "soulTime", "I")
                                && p.hasField(brewCauldron, "quaff", "I")
                                && p.hasField(brewCauldron, "takeBrew", "I")
                                && p.hasField(brewCauldron, "update", "I")
                                && p.hasField(brewCauldron, "velocity", "F")
                                && p.hasField(brewCauldron, "isAquatic", "Z")
                                && p.hasField(brewCauldron, "isFireProof", "Z")
                                && p.hasField(brewCauldron, "lingering", "F")
                                && p.hasMethod(brewCauldron, "tick", "()V")
                                && p.hasMethod(brewCauldron, "findCandlesticks", "()V")
                                && p.hasMethod(brewCauldron, "markUpdated", "()V"))
                .mixin("GoetyBlockDarkAltarMixin", goetyBlockProp, p ->
                        p.hasField(darkAltar, "currentRitualRecipe", "Lcom/Polarice3/Goety/common/crafting/RitualRecipe;")
                                && p.hasField(darkAltar, "currentRitualRecipeId", "Lnet/minecraft/resources/ResourceLocation;")
                                && p.hasField(darkAltar, "castingPlayerId", "Ljava/util/UUID;")
                                && p.hasField(darkAltar, "castingPlayer", "Lnet/minecraft/world/entity/player/Player;")
                                && p.hasField(darkAltar, "remainingAdditionalIngredients", "Ljava/util/List;")
                                && p.hasField(darkAltar, "consumedIngredients", "Ljava/util/List;")
                                && p.hasField(darkAltar, "experienceTaken", "I")
                                && p.hasField(darkAltar, "sacrificeProvided", "Z")
                                && p.hasField(darkAltar, "currentTime", "I")
                                && p.hasField(darkAltar, "structureTime", "I")
                                && p.hasField(darkAltar, "convertTime", "I")
                                && p.hasMethod(darkAltar, "tick", "()V")
                                && p.hasMethod(darkAltar, "stopRitual", "(Z)V"))
                .mixin("GoetyBlockNecroBrazierMixin", goetyBlockProp, p ->
                        p.hasField(necroBrazier, "candlestickBlockEntityList", "Ljava/util/List;")
                                && p.hasField(necroBrazier, "recipe", "Lcom/Polarice3/Goety/common/crafting/BrazierRecipe;")
                                && p.hasField(necroBrazier, "recipeId", "Lnet/minecraft/resources/ResourceLocation;")
                                && p.hasField(necroBrazier, "currentTime", "I")
                                && p.hasMethod(necroBrazier, "isEmpty", "()Z")
                                && p.hasMethod(necroBrazier, "tick", "()V")
                                && p.hasMethod(necroBrazier, "findCandlesticks", "()V")
                                && p.hasMethod(necroBrazier, "stopBrazier", "(Z)V"))
                .mixin("GoetyBlockWindBlowerMixin", goetyBlockProp, p ->
                        p.hasMethod(windBlower, "tick", "()V")
                                && p.methodCalls(windBlower, "tick", "()V",
                                "net/minecraft/world/level/Level", "sendBlockUpdated",
                                "(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;I)V"))
                .mixin("GoetyBlockFinderMixin", goetyBlockProp, p ->
                        p.hasMethod(blockFinder, "findBlockEntity",
                                "(Lnet/minecraft/world/level/block/entity/BlockEntityType;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;III)Lnet/minecraft/world/level/block/entity/BlockEntity;"))
                .mixin("GoetyRitualCheckerModernMixin", goetyRitualProp, p ->
                        p.hasField(ritualChecker, "level", "Lnet/minecraft/world/level/Level;")
                                && p.hasField(ritualChecker, "initialPos", "Lnet/minecraft/core/BlockPos;")
                                && p.hasField(ritualChecker, "predicate", "Ljava/util/function/Predicate;")
                                && p.hasField(ritualChecker, "blockEntityPredicate", "Ljava/util/function/Predicate;")
                                && p.hasMethod(ritualChecker, "checkBlocks", "(Z)Z"))
                .mixin("GoetyRitualRequirementsMixin", goetyRitualProp, p ->
                        p.hasMethod(ritualReq, "getStructures",
                                "(Ljava/lang/String;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/Level;)Z"))
                .mixin("GoetyBlockBarracksMixin", goetyBlockProp, p ->
                        p.hasMethod(barracks, "getEntityTrainTo", "()Lnet/minecraft/nbt/CompoundTag;")
                                && p.hasMethod(barracks, "getTrainedMob",
                                "(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/entity/EntityType;")
                                && p.hasMethod(barracks, "serverTick",
                                "(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lcom/Polarice3/Goety/common/blocks/entities/BarracksBlockEntity;)V"))
                .mixin("GoetyBlockIllagerTrainMixin", goetyBlockProp, p ->
                        p.methodCalls(illagerServant, "trainSpeed",
                                "(Lnet/minecraft/world/entity/EntityType;)I",
                                "net/minecraft/world/entity/EntityType", "create",
                                "(Lnet/minecraft/world/level/Level;)Lnet/minecraft/world/entity/Entity;"))
                .mixin("GoetyBlockNeollagerTrainMixin", goetyBlockProp, p ->
                        p.methodCalls(neollager, "canTrain",
                                "(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/entity/EntityType;)Z",
                                "net/minecraft/world/entity/EntityType", "create",
                                "(Lnet/minecraft/world/level/Level;)Lnet/minecraft/world/entity/Entity;"))
                .mixin("GoetyBlockWorldgenSpawnersMixin", goetyBlockProp, p ->
                        p.methodCalls(gravestone, "summonLimit", "()Z",
                                "net/minecraft/server/level/ServerLevel", "getAllEntities", "()Ljava/lang/Iterable;")
                                && p.methodCalls(spiderNest, "summonLimit", "()Z",
                                "net/minecraft/server/level/ServerLevel", "getAllEntities", "()Ljava/lang/Iterable;")
                                && p.methodCalls(blazingCage, "summonLimit", "()Z",
                                "net/minecraft/server/level/ServerLevel", "getAllEntities", "()Ljava/lang/Iterable;"))
                .mixin("GoetyBlockOssuarySpawnerMixin", goetyBlockProp, p ->
                        p.hasClass(ossuary)
                                && p.methodCalls(ossuary, "summonLimit", "()Z",
                                "net/minecraft/server/level/ServerLevel", "getAllEntities", "()Ljava/lang/Iterable;"))
                .mixin("GoetyBlockTrainingLimitMixin", goetyBlockProp, p ->
                        p.methodCalls(trainingBe, "tick",
                                "(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lcom/Polarice3/Goety/common/blocks/entities/TrainingBlockEntity;)V",
                                "com/Polarice3/Goety/common/blocks/entities/TrainingBlockEntity", "summonLimit", "()Z"))
                .group(List.of("GoetyRitualPedestalsMixin"),
                        "stannum.goetyFastRituals", p ->
                        matchesBody(p, "com.Polarice3.Goety.common.ritual.Ritual", "getPedestals,pedestalRange",
                                        "4efd20f1cc6f9b468a87e111dbfcb2476d25d6617091e29b43c491358e5f137e"))
                .group(List.of("GoetyEventSoulEnergyMixin"),
                        "stannum.goetyFastEvents", p ->
                        matchesBody(p, "com.Polarice3.Goety.common.events.SoulEnergyEvents", "onPlayerTick",
                                        "5ba4abdf214998300c5c4e5e26672d6d1a4f33f363edb788757ae7d503daef9d"))
                .group(List.of("GoetyCapSEHelperMixin"),
                        "stannum.goetyFastCapabilities", p ->
                        matchesBody(p, "com.Polarice3.Goety.utils.SEHelper", "setTicksInAir,sendSEUpdatePacket,getCapability",
                                        "2d908262f9ec785a33a9a4aaf912f42a2787c978b07a84d45cfa98d7bcfa0a35")
                                && matchesBody(p, "com.Polarice3.Goety.common.events.SoulEnergyEvents", "onPlayerTick",
                                        "5ba4abdf214998300c5c4e5e26672d6d1a4f33f363edb788757ae7d503daef9d"))
                .group(List.of("GoetyEventEffectsUtilMixin"),
                        "stannum.goetyFastEvents", p ->
                        matchesBody(p, "com.Polarice3.Goety.utils.EffectsUtil", "addEffectToAllAround",
                                        "c29163903582bc43db275f5f5deeac2311656622a8ead563057d80c5c4dc4b71"))
                .group(List.of("GoetyClientWandUtilMixin"),
                        List.of(goetyCapProp, "stannum.goetyFastWandUtil"), p ->
                        matchesBody(p, "com.Polarice3.Goety.utils.WandUtil", "findWand,findWandOnHand,findFocus,findFocusOnHand,getSpell,getSpellOnHand,enchantedFocus,getLevels,isMatchingItem",
                                        "1762ce7749c4406389c2a006877e6c795c43fff43b66fee48fe68d362e2bada9"));
    }
}
