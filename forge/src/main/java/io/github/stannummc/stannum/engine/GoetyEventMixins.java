package io.github.stannummc.stannum.engine;

import java.util.List;

final class GoetyEventMixins {
    private GoetyEventMixins() {}

    static void register(MixinModule.Builder module) {
        String goetyCapProp = "stannum.goetyFastCapabilities";
        String goetyEventProp = "stannum.goetyFastEvents";
        String goetyBlockProp = "stannum.goetyFastBlockEntities";
        String goetyRitualProp = "stannum.goetyFastRituals";
        String seHelper = GoetyMixinModules.SOUL_ENERGY_HELPER;
        String miscCapHelper = "com.Polarice3.Goety.utils.MiscCapHelper";
        String lichdomHelper = "com.Polarice3.Goety.utils.LichdomHelper";
        String focusCooldown = "com.Polarice3.Goety.common.capabilities.soulenergy.FocusCooldown";
        String soulEnergyEvents = "com.Polarice3.Goety.common.events.SoulEnergyEvents";
        String effectsUtil = "com.Polarice3.Goety.utils.EffectsUtil";
        String itemHelper = "com.Polarice3.Goety.utils.ItemHelper";
        String itemEvents = "com.Polarice3.Goety.common.events.ItemEvents";
        String potionEvents = "com.Polarice3.Goety.common.events.PotionEvents";
        String lichEvents = "com.Polarice3.Goety.common.events.LichEvents";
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

        module.mixin("GoetyCapSEHelperMixin", goetyCapProp, p ->
                        p.hasMethod(seHelper, "getCapability",
                                "(Lnet/minecraft/world/entity/player/Player;)Lcom/Polarice3/Goety/common/capabilities/soulenergy/ISoulEnergy;")
                                && p.hasMethod(seHelper, "isGrudged",
                                "(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/entity/LivingEntity;)Z")
                                && p.hasMethod(seHelper, "isAlly",
                                "(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/entity/LivingEntity;)Z")
                                && p.hasMethod(seHelper, "isGrounded",
                                "(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/entity/LivingEntity;)Z")
                                && p.hasMethod(seHelper, "setTicksInAir",
                                "(Lnet/minecraft/world/entity/player/Player;I)V"))
                .mixin("GoetyCapMiscHelperMixin", goetyCapProp, p ->
                        p.hasMethod(miscCapHelper, "getCapability",
                                "(Lnet/minecraft/world/entity/LivingEntity;)Lcom/Polarice3/Goety/common/capabilities/misc/IMisc;"))
                .mixin("GoetyCapLichdomHelperMixin", goetyCapProp, p ->
                        p.hasMethod(lichdomHelper, "getCapability",
                                "(Lnet/minecraft/world/entity/player/Player;)Lcom/Polarice3/Goety/common/capabilities/lichdom/ILichdom;"))
                .mixin("GoetyCooldownSpecificMixin", goetyCapProp, p ->
                        p.hasField(focusCooldown, "cooldownsSpecific", "Ljava/util/Map;")
                                && p.hasMethod(focusCooldown, "isOnSpecificCooldown", "(Lnet/minecraft/world/item/ItemStack;)Z")
                                && p.hasMethod(focusCooldown, "getSpecificCooldownPercent", "(Lnet/minecraft/world/item/ItemStack;)F"))
                .mixin("GoetyEventSoulEnergyMixin", goetyEventProp, p ->
                        p.methodCalls(soulEnergyEvents, "onPlayerTick",
                                "(Lnet/minecraftforge/event/TickEvent$PlayerTickEvent;)V",
                                "java/util/Set", "removeIf", "(Ljava/util/function/Predicate;)Z"))
                .mixin("GoetyEventEffectsUtilMixin", goetyEventProp, p ->
                        p.hasMethod(effectsUtil, "canAffectLich",
                                "(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/level/Level;)Z")
                                && p.hasMethod(effectsUtil, "addEffectToAllAround",
                                "(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;DLnet/minecraft/world/effect/MobEffectInstance;I)Ljava/util/List;"))
                .mixin("GoetyItemRepairTickMixin", goetyEventProp, p ->
                        p.hasMethod(itemHelper, "repairTick",
                                "(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/Entity;Z)V")
                                && p.methodHasIntConstant(itemHelper, "repairTick",
                                "(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/Entity;Z)V", 20))
                .mixin("GoetyEventItemTickLegacyMixin", goetyEventProp, p ->
                        p.methodCalls(itemEvents, "PlayerTick",
                                "(Lnet/minecraftforge/event/TickEvent$PlayerTickEvent;)V",
                                "java/util/UUID", "fromString", "(Ljava/lang/String;)Ljava/util/UUID;")
                                || p.methodCalls(itemEvents, "LivingEffects",
                                "(Lnet/minecraftforge/event/entity/living/LivingEvent$LivingTickEvent;)V",
                                "java/util/UUID", "fromString", "(Ljava/lang/String;)Ljava/util/UUID;"))
                .mixin("GoetyEventPotionTickLegacyMixin", goetyEventProp, p ->
                        p.methodCalls(potionEvents, "LivingEffects",
                                "(Lnet/minecraftforge/event/entity/living/LivingEvent$LivingTickEvent;)V",
                                "java/util/UUID", "fromString", "(Ljava/lang/String;)Ljava/util/UUID;")
                                || p.methodCalls(potionEvents, "ChargeEffect",
                                "(Lnet/minecraftforge/event/entity/living/LivingEvent$LivingTickEvent;)V",
                                "java/util/UUID", "fromString", "(Ljava/lang/String;)Ljava/util/UUID;"))
                .mixin("GoetyEventLichTickLegacyMixin", goetyEventProp, p ->
                        p.methodCalls(lichEvents, "onPlayerLichdom",
                                "(Lnet/minecraftforge/event/TickEvent$PlayerTickEvent;)V",
                                "java/util/UUID", "fromString", "(Ljava/lang/String;)Ljava/util/UUID;"))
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
                                "net/minecraft/world/level/Level", "m_7260_",
                                "(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;I)V"))
                .mixin("GoetyBlockFinderMixin", goetyBlockProp, p ->
                        p.hasMethod(blockFinder, "findBlockEntity",
                                "(Lnet/minecraft/world/level/block/entity/BlockEntityType;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;III)Lnet/minecraft/world/level/block/entity/BlockEntity;"))
                .mixin("GoetyRitualPedestalsMixin", goetyRitualProp, p ->
                        p.hasField(ritual, "PEDESTAL_RANGE", "I")
                                && p.hasMethod(ritual, "getPedestals",
                                "(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)Ljava/util/List;"))
                .mixin("GoetyRitualCheckerLegacyMixin", goetyRitualProp, p ->
                        p.hasField(ritualChecker, "level", "Lnet/minecraft/world/level/Level;")
                                && p.hasField(ritualChecker, "initialPos", "Lnet/minecraft/core/BlockPos;")
                                && p.hasField(ritualChecker, "predicate", "Ljava/util/function/Predicate;")
                                && p.hasMethod(ritualChecker, "checkBlocks", "()Z")
                                && !p.hasMethod(ritualChecker, "checkBlocks", "(Z)Z"))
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
                                "net/minecraft/world/entity/EntityType", "m_20615_",
                                "(Lnet/minecraft/world/level/Level;)Lnet/minecraft/world/entity/Entity;"))
                .mixin("GoetyBlockNeollagerTrainMixin", goetyBlockProp, p ->
                        p.methodCalls(neollager, "canTrain",
                                "(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/entity/EntityType;)Z",
                                "net/minecraft/world/entity/EntityType", "m_20615_",
                                "(Lnet/minecraft/world/level/Level;)Lnet/minecraft/world/entity/Entity;"))
                .mixin("GoetyBlockWorldgenSpawnersMixin", goetyBlockProp, p ->
                        p.methodCalls(gravestone, "summonLimit", "()Z",
                                "net/minecraft/server/level/ServerLevel", "m_8583_", "()Ljava/lang/Iterable;")
                                && p.methodCalls(spiderNest, "summonLimit", "()Z",
                                "net/minecraft/server/level/ServerLevel", "m_8583_", "()Ljava/lang/Iterable;")
                                && p.methodCalls(blazingCage, "summonLimit", "()Z",
                                "net/minecraft/server/level/ServerLevel", "m_8583_", "()Ljava/lang/Iterable;"))
                .mixin("GoetyBlockOssuarySpawnerMixin", goetyBlockProp, p ->
                        p.hasClass(ossuary)
                                && p.methodCalls(ossuary, "summonLimit", "()Z",
                                "net/minecraft/server/level/ServerLevel", "m_8583_", "()Ljava/lang/Iterable;"))
                .mixin("GoetyBlockTrainingLimitMixin", goetyBlockProp, p ->
                        p.methodCalls(trainingBe, "tick",
                                "(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lcom/Polarice3/Goety/common/blocks/entities/TrainingBlockEntity;)V",
                                "com/Polarice3/Goety/common/blocks/entities/TrainingBlockEntity", "summonLimit", "()Z"))
                .mixin("GoetyCapProvidersMixin", goetyCapProp, p -> {
                    String miscProv = "com.Polarice3.Goety.common.capabilities.misc.MiscProvider";
                    String lichProv = "com.Polarice3.Goety.common.capabilities.lichdom.LichProvider";
                    String seProv = "com.Polarice3.Goety.common.capabilities.soulenergy.SEProvider";
                    String barterProv = "com.Polarice3.Goety.common.capabilities.witchbarter.WitchBarterProvider";
                    String getCap2 = "(Lnet/minecraftforge/common/capabilities/Capability;"
                            + "Lnet/minecraft/core/Direction;)Lnet/minecraftforge/common/util/LazyOptional;";
                    String capDesc = "Lnet/minecraftforge/common/capabilities/Capability;";
                    return p.hasField(miscProv, "CAPABILITY", capDesc)
                            && p.hasField(miscProv, "instance", "Lcom/Polarice3/Goety/common/capabilities/misc/IMisc;")
                            && p.hasMethod(miscProv, "getCapability", getCap2)
                            && p.hasField(lichProv, "CAPABILITY", capDesc)
                            && p.hasField(lichProv, "instance", "Lcom/Polarice3/Goety/common/capabilities/lichdom/ILichdom;")
                            && p.hasMethod(lichProv, "getCapability", getCap2)
                            && p.hasField(seProv, "CAPABILITY", capDesc)
                            && p.hasField(seProv, "instance", "Lcom/Polarice3/Goety/common/capabilities/soulenergy/ISoulEnergy;")
                            && p.hasMethod(seProv, "getCapability", getCap2)
                            && p.hasField(barterProv, "CAPABILITY", capDesc)
                            && p.hasField(barterProv, "instance", "Lcom/Polarice3/Goety/common/capabilities/witchbarter/IWitchBarter;")
                            && p.hasMethod(barterProv, "getCapability", getCap2);
                })
                .mixin("GoetyEventModLivingMixin", goetyEventProp, p -> {
                    String modEvents = "com.Polarice3.Goety.common.events.ModEvents";
                    String livingTickDesc = "(Lnet/minecraftforge/event/entity/living/LivingEvent$LivingTickEvent;)V";
                    String livingIntDesc = "(Lnet/minecraft/world/entity/LivingEntity;)I";
                    return p.methodCallsOnce(modEvents, "LivingEffects", livingTickDesc,
                            "net/minecraftforge/event/entity/living/LivingEvent$LivingTickEvent",
                            "getEntity", "()Lnet/minecraft/world/entity/LivingEntity;")
                            && p.methodCalls(modEvents, "LivingEffects", livingTickDesc,
                            miscCapHelper, "getClientTargetID", livingIntDesc)
                            && p.methodCalls(modEvents, "LivingEffects", livingTickDesc,
                            miscCapHelper, "getShields", livingIntDesc)
                            && p.methodCalls(modEvents, "LivingEffects", livingTickDesc,
                            miscCapHelper, "getShieldTime", livingIntDesc)
                            && p.methodCalls(modEvents, "LivingEffects", livingTickDesc,
                            miscCapHelper, "getShieldCool", livingIntDesc)
                            && p.methodCalls(modEvents, "LivingEffects", livingTickDesc,
                            miscCapHelper, "getShakeTime", livingIntDesc);
                })
                .mixin("GoetyClientWandUtilMixin", List.of(goetyCapProp, "stannum.goetyFastWandUtil"), p -> {
                    String wandUtil = "com.Polarice3.Goety.utils.WandUtil";
                    String livingToStack = "(Lnet/minecraft/world/entity/LivingEntity;)Lnet/minecraft/world/item/ItemStack;";
                    String handToStack = "(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/InteractionHand;)"
                            + "Lnet/minecraft/world/item/ItemStack;";
                    return p.hasMethod(wandUtil, "findWand", livingToStack)
                            && p.hasMethod(wandUtil, "findWandOnHand", handToStack)
                            && p.methodCalls(wandUtil, "findFocus", livingToStack, wandUtil, "findWand", livingToStack)
                            && GoetyMixinModules.usesLegacyFocus(p, "findFocus", livingToStack)
                            && GoetyMixinModules.usesLegacyFocus(p, "findFocusOnHand", handToStack)
                            && p.hasMethod(wandUtil, "getSpell",
                            "(Lnet/minecraft/world/entity/LivingEntity;)Lcom/Polarice3/Goety/api/magic/ISpell;")
                            && p.hasMethod(wandUtil, "getSpellOnHand",
                            "(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/InteractionHand;)"
                                    + "Lcom/Polarice3/Goety/api/magic/ISpell;")
                            && p.hasMethod(wandUtil, "enchantedFocus", "(Lnet/minecraft/world/entity/LivingEntity;)Z")
                            && p.methodCallsOnce(wandUtil, "getLevels",
                            "(Lnet/minecraft/world/item/enchantment/Enchantment;Lnet/minecraft/world/entity/LivingEntity;)I",
                            wandUtil, "enchantedFocus", "(Lnet/minecraft/world/entity/LivingEntity;)Z")
                            && p.methodCallsOnce(wandUtil, "getLevels",
                            "(Lnet/minecraft/world/item/enchantment/Enchantment;Lnet/minecraft/world/entity/LivingEntity;)I",
                            wandUtil, "findFocus", livingToStack);
                });
    }
}
