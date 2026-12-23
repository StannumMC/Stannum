package io.github.stannummc.stannum.engine;

import java.util.List;
import static io.github.stannummc.stannum.engine.MixinModules.matchesBody;

final class GoetyEntityMixins {
    private GoetyEntityMixins() {}

    static void register(MixinModule.Builder module) {
        String entityFinder = "com.Polarice3.Goety.utils.EntityFinder";
        String curiosFinder = "com.Polarice3.Goety.utils.CuriosFinder";
        String iOwned = "com.Polarice3.Goety.api.entities.IOwned";
        String iServant = "com.Polarice3.Goety.api.entities.ally.IServant";
        String owned = "com.Polarice3.Goety.common.entities.neutral.Owned";
        String summoned = "com.Polarice3.Goety.common.entities.ally.Summoned";
        String spiderServant = "com.Polarice3.Goety.common.entities.ally.spider.AbstractSpiderServant";
        String servantUtil = "com.Polarice3.Goety.utils.ServantUtil";
        String apostle = "com.Polarice3.Goety.common.entities.boss.Apostle";
        String obsidianMonolith = "com.Polarice3.Goety.common.entities.neutral.AbstractObsidianMonolith";
        String graveGolem = "com.Polarice3.Goety.common.entities.ally.undead.GraveGolem";
        String graveMonstrosity = "com.Polarice3.Goety.common.entities.ally.undead.GraveMonstrosity";
        String redstoneMonstrosity = "com.Polarice3.Goety.common.entities.ally.golem.RedstoneMonstrosity";
        String hostileMonstrosity = "com.Polarice3.Goety.common.entities.hostile.illagers.HostileRedstoneMonstrosity";
        String minister = "com.Polarice3.Goety.common.entities.hostile.illagers.Minister";
        String blackBeast = "com.Polarice3.Goety.common.entities.ally.BlackBeast";
        String broodMother = "com.Polarice3.Goety.common.entities.neutral.AbstractBroodMother";
        String wildfire = "com.Polarice3.Goety.common.entities.neutral.Wildfire";
        String necro = "com.Polarice3.Goety.common.entities.neutral.AbstractNecromancer";
        String livingPredDesc = "(Lnet/minecraft/world/entity/LivingEntity;)Z";
        String levelFilteredScanDesc = "(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;";
        String entityEventDesc = "(Lnet/minecraft/world/entity/Entity;B)V";

        module.mixin("GoetyFinderEntityUuidMixin", "stannum.goetyFastUuidLookup", p ->
                        p.hasMethod(entityFinder, "getPlayerByUuiDGlobal", "(Ljava/util/UUID;)Ljava/util/Optional;")
                                && p.hasMethod(entityFinder, "getServerPlayersByUuiD",
                                "(Lnet/minecraft/server/MinecraftServer;Ljava/util/UUID;)Lnet/minecraft/world/entity/player/Player;")
                                && p.hasMethod(entityFinder, "getEntityByUuiDGlobal", "(Ljava/util/UUID;)Ljava/util/Optional;")
                                && p.hasMethod(entityFinder, "getEntityByUuiDGlobal",
                                "(Lnet/minecraft/server/MinecraftServer;Ljava/util/UUID;)Ljava/util/Optional;")
                                && p.hasMethod(entityFinder, "getEntityByUuiD",
                                "(Lnet/minecraft/world/level/Level;Ljava/util/UUID;)Lnet/minecraft/world/entity/Entity;")
                                && p.hasMethod(entityFinder, "getEntityByUuiD",
                                "(Lnet/minecraft/server/MinecraftServer;Ljava/util/UUID;)Lnet/minecraft/world/entity/Entity;")
                                && p.hasMethod(entityFinder, "getLivingEntityByUuiD",
                                "(Lnet/minecraft/world/level/Level;Ljava/util/UUID;)Lnet/minecraft/world/entity/LivingEntity;")
                                && p.hasMethod(entityFinder, "getLivingEntityByUuiD",
                                "(Lnet/minecraft/server/MinecraftServer;Ljava/util/UUID;)Lnet/minecraft/world/entity/LivingEntity;"))
                .mixin("GoetyFinderCuriosMixin", "stannum.goetyCuriosCrownCache", p ->
                        p.hasMethod(curiosFinder, "hasFrostCrown", livingPredDesc)
                                && p.hasMethod(curiosFinder, "hasWindCrown", livingPredDesc)
                                && p.hasMethod(curiosFinder, "hasStormCrown", livingPredDesc)
                                && p.hasMethod(curiosFinder, "hasWildCrown", livingPredDesc)
                                && p.hasMethod(curiosFinder, "hasAmethystNecklace", livingPredDesc)
                                && p.hasMethod(curiosFinder, "hasNetherCrown", livingPredDesc)
                                && p.hasMethod(curiosFinder, "hasAbyssCrown", livingPredDesc)
                                && p.hasMethod(curiosFinder, "hasVoidCrown", livingPredDesc)
                                && p.hasMethod(curiosFinder, "hasUndeadCrown", livingPredDesc)
                                && p.hasMethod(curiosFinder, "hasNecroCrown", livingPredDesc)
                                && p.hasMethod(curiosFinder, "hasNamelessCrown", livingPredDesc)
                                && p.hasMethod(curiosFinder, "hasAbyssRobes", livingPredDesc)
                                && p.hasMethod(curiosFinder, "hasWildRobe", livingPredDesc)
                                && p.hasMethod(curiosFinder, "hasGeoRobe", livingPredDesc)
                                && p.hasMethod(curiosFinder, "hasFrostRobes", livingPredDesc)
                                && p.hasMethod(curiosFinder, "hasWindRobes", livingPredDesc)
                                && p.hasMethod(curiosFinder, "hasWindyRobes", livingPredDesc)
                                && p.hasMethod(curiosFinder, "hasStormRobes", livingPredDesc)
                                && p.hasMethod(curiosFinder, "hasNetherRobe", livingPredDesc)
                                && p.hasMethod(curiosFinder, "hasVoidRobe", livingPredDesc)
                                && p.hasMethod(curiosFinder, "hasUndeadCape", livingPredDesc)
                                && p.hasMethod(curiosFinder, "hasNecroCape", livingPredDesc)
                                && p.hasMethod(curiosFinder, "hasNamelessCape", livingPredDesc)
                                && p.hasMethod(curiosFinder, "hasUnholyHat", livingPredDesc)
                                && p.hasMethod(curiosFinder, "hasUnholyRobe", livingPredDesc)
                                && p.hasMethod(curiosFinder, "hasDarkRobe", livingPredDesc)
                                && p.hasMethod(curiosFinder, "hasMagicHat", livingPredDesc)
                                && p.hasMethod(curiosFinder, "hasIllusionRobe", livingPredDesc)
                                && p.hasMethod(curiosFinder, "hasWitchHat", livingPredDesc)
                                && p.hasMethod(curiosFinder, "hasWitchRobe", livingPredDesc)
                                && p.hasMethod(curiosFinder, "hasWarlockRobe", livingPredDesc))
                .mixin("GoetyServantGuardScanModernMixin", "stannum.goetyServantGuardScan", p ->
                        p.hasMethod(iOwned, "targetingTick", "()V")
                                && !p.hasMethod(owned, "targetingTick", "()V")
                                && !p.hasMethod(spiderServant, "targetingTick", "()V"))
                .mixin("GoetyServantHealMixin", "stannum.goetyServantHealGate", p ->
                        p.hasMethod(servantUtil, "healServant",
                                "(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/entity/LivingEntity;)V"))
                .mixin("GoetyServantChunkAndBoundMixin", "stannum.goetyServantChunkLoad", p ->
                        p.hasMethod(iServant, "getBoundLevel", "()Lnet/minecraft/resources/ResourceKey;")
                                && p.hasMethod(iServant, "shouldChunkLoad", "()Z")
                                && p.hasMethod(summoned, "getTicketTime", "()J")
                                && p.hasMethod(summoned, "setTicketTime", "(J)V")
                                && p.hasMethod(summoned, "decreaseTicketTime", "()J")
                                && p.hasMethod(spiderServant, "getTicketTime", "()J")
                                && p.hasMethod(spiderServant, "setTicketTime", "(J)V")
                                && p.hasMethod(spiderServant, "decreaseTicketTime", "()J")
                                && !p.hasMethod(summoned, "chunkLoad", "()V")
                                && !p.hasMethod(spiderServant, "chunkLoad", "()V"))
                .mixin("GoetyBossApostleScanMixin", "stannum.goetyApostleScan", p ->
                        p.methodCalls(apostle, "aiStep", "()V",
                                "net/minecraft/world/level/Level", "getEntitiesOfClass",
                                "(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;")
                                && p.methodCalls(apostle, "aiStep", "()V",
                                "net/minecraft/world/level/Level", "getEntitiesOfClass", levelFilteredScanDesc)
                                && p.methodCalls(apostle, "aiStep", "()V",
                                "net/minecraft/world/level/Level", "broadcastEntityEvent", entityEventDesc))
                .mixin("GoetyBossApostleAsyncTeleportMixin", "stannum.goetyApostleAsyncTeleportFix", p ->
                        p.hasField(apostle, "pendingTeleportSearch", "Ljava/util/concurrent/CompletableFuture;")
                                && p.methodCalls(apostle, "teleport", "()V",
                                "java/util/concurrent/CompletableFuture", "supplyAsync",
                                "(Ljava/util/function/Supplier;)Ljava/util/concurrent/CompletableFuture;")
                                && p.methodCalls(apostle, "teleportTowards", "(Lnet/minecraft/world/entity/Entity;)V",
                                "java/util/concurrent/CompletableFuture", "supplyAsync",
                                "(Ljava/util/function/Supplier;)Ljava/util/concurrent/CompletableFuture;"))
                .mixin("GoetyBossObsidianMonolithMixin", "stannum.goetyObsidianMonolithScan", p ->
                        p.methodCalls(obsidianMonolith, "aiStep", "()V",
                                "net/minecraft/world/level/Level", "getEntitiesOfClass", levelFilteredScanDesc)
                                && p.methodCalls(obsidianMonolith, "ownerlessBehavior", "()V",
                                "net/minecraft/world/level/Level", "getEntitiesOfClass", levelFilteredScanDesc))
                .mixin("GoetyBossObsidianMonolithModernMixin", "stannum.goetyObsidianMonolithScan", p ->
                        p.hasField(obsidianMonolith, "spawnMiniBossCool", "I")
                                && p.methodCalls(obsidianMonolith, "ownerlessBehavior", "()V",
                                "net/minecraft/server/level/ServerLevel", "getNearbyEntities",
                                "(Ljava/lang/Class;Lnet/minecraft/world/entity/ai/targeting/TargetingConditions;"
                                        + "Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"))
                .group(List.of(
                        "GoetyBossGolemSyncMixin",
                        "GoetyBossMinisterSyncMixin"
                ), "stannum.goetyBossSyncDedup", p ->
                        p.methodCalls(graveGolem, "tick", "()V", "net/minecraft/world/level/Level", "broadcastEntityEvent", entityEventDesc)
                                && p.methodCalls(redstoneMonstrosity, "tick", "()V", "net/minecraft/world/level/Level", "broadcastEntityEvent", entityEventDesc)
                                && p.methodCalls(hostileMonstrosity, "tick", "()V", "net/minecraft/world/level/Level", "broadcastEntityEvent", entityEventDesc)
                                && p.methodCalls(minister, "tick", "()V", "net/minecraft/server/level/ServerLevel", "broadcastEntityEvent", entityEventDesc))
                .mixin("GoetyBossGraveMonstrosityMixin", "stannum.goetyBossSyncDedup", p ->
                        p.hasClass(graveMonstrosity)
                                && p.methodCalls(graveMonstrosity, "tick", "()V", "net/minecraft/world/level/Level", "broadcastEntityEvent", entityEventDesc)
                                && p.methodCalls(graveMonstrosity, "tick", "()V", "net/minecraft/world/level/Level", "getEntitiesOfClass", levelFilteredScanDesc))
                .group(List.of(
                        "GoetyEntityNecromancerCoolAccessMixin",
                        "GoetyAiNecromancerBaseGoalMixin",
                        "GoetyAiNecromancerSummonGoalsMixin"
                ), "stannum.goetyAiGoalPreconditions", p ->
                        p.hasField(necro, "spellCooldown", "I")
                                && p.hasField(necro + "$SummoningSpellGoal", "this$0",
                                "Lcom/Polarice3/Goety/common/entities/neutral/AbstractNecromancer;")
                                && p.hasMethod(necro + "$SummonZombieSpell", "canUse", "()Z")
                                && p.hasMethod("com.Polarice3.Goety.common.entities.neutral.DrownedNecromancer$SummonServantSpell", "canUse", "()Z")
                                && p.hasMethod("com.Polarice3.Goety.common.entities.neutral.AbstractWitherNecromancer$SummonServantSpell", "canUse", "()Z")
                                && p.hasMethod("com.Polarice3.Goety.common.entities.neutral.AbstractCairnNecromancer$SummonServantSpell", "canUse", "()Z")
                                && p.hasMethod("com.Polarice3.Goety.common.entities.neutral.AbstractMossyNecromancer$SummonServantSpell", "canUse", "()Z"))
                .group(List.of(
                        "GoetyAiApostleDamnedGoalMixin",
                        "GoetyAiApostleMonolithGoalMixin",
                        "GoetyAiApostleFireRainGoalMixin",
                        "GoetyAiApostleRangedSummonGoalMixin",
                        "GoetyAiApostleFireTornadoGoalMixin"
                ), "stannum.goetyAiGoalPreconditions", p -> {
                    String apDesc = "Lcom/Polarice3/Goety/common/entities/boss/Apostle;";
                    for (String sub : List.of("DamnedSpellGoal", "MonolithSpellGoal", "FireRainSpellGoal",
                            "RangedSummonSpellGoal", "FireTornadoSpellGoal")) {
                        String g = apostle + "$" + sub;
                        if (!p.hasField(g, "this$0", apDesc) || !p.hasMethod(g, "canUse", "()Z")) {
                            return false;
                        }
                    }
                    return p.hasField(apostle, "toTeleportTime", "I") && p.hasMethod(apostle, "spellStart", "()I");
                })
                .group(List.of(
                        "GoetyEntitySummonCoolAccessMixin",
                        "GoetyAiRedstoneMonstrosityGoalMixin",
                        "GoetyAiHostileMonstrosityGoalMixin",
                        "GoetyAiGraveGolemGoalMixin",
                        "GoetyAiBlackBeastGoalMixin",
                        "GoetyAiBroodMotherGoalMixin",
                        "GoetyAiWildfireGoalMixin"
                ), "stannum.goetyAiGoalPreconditions", p ->
                        p.hasField(redstoneMonstrosity, "summonCool", "I")
                                && p.hasField(hostileMonstrosity, "summonCool", "I")
                                && p.hasField(graveGolem, "summonCool", "I")
                                && p.hasField(blackBeast, "summonCool", "I")
                                && p.hasField(redstoneMonstrosity + "$SummonGoal", "mob",
                                "Lcom/Polarice3/Goety/common/entities/ally/golem/RedstoneMonstrosity;")
                                && p.hasMethod(redstoneMonstrosity + "$SummonGoal", "canUse", "()Z")
                                && p.hasField(hostileMonstrosity + "$SummonGoal", "mob",
                                "Lcom/Polarice3/Goety/common/entities/hostile/illagers/HostileRedstoneMonstrosity;")
                                && p.hasMethod(hostileMonstrosity + "$SummonGoal", "canUse", "()Z")
                                && p.hasField(graveGolem + "$SummonGoal", "this$0",
                                "Lcom/Polarice3/Goety/common/entities/ally/undead/GraveGolem;")
                                && p.hasMethod(graveGolem + "$SummonGoal", "canUse", "()Z")
                                && p.hasField(blackBeast + "$SummonGoal", "this$0",
                                "Lcom/Polarice3/Goety/common/entities/ally/BlackBeast;")
                                && p.hasMethod(blackBeast + "$SummonGoal", "canUse", "()Z")
                                && p.hasField(broodMother + "$SummonSpiders", "this$0",
                                "Lcom/Polarice3/Goety/common/entities/neutral/AbstractBroodMother;")
                                && p.hasMethod(broodMother + "$SummonSpiders", "canUse", "()Z")
                                && p.hasField(wildfire + "$SummonBlazes", "this$0",
                                "Lcom/Polarice3/Goety/common/entities/neutral/Wildfire;")
                                && p.hasMethod(wildfire + "$SummonBlazes", "canUse", "()Z"))
                .group(List.of("GoetyEntityAuxOwnerCacheMixin"),
                        "stannum.goetyOwnerCache", p ->
                        matchesBody(p, "com.Polarice3.Goety.common.entities.neutral.VampireBat", "getTrueOwner,setOwnerId",
                                        "0fb6807c432ca88182f3ffdd94623831def729c8ddb8b9999753fa149a40a0a0")
                                && matchesBody(p, "com.Polarice3.Goety.common.entities.projectiles.AbstractCyclone", "getTrueOwner,setOwnerId",
                                        "f651181394aa932de92d371af511b23709139e628e2872dadb295496a471b92d"))
                .group(List.of("GoetyEntitySpellOwnerCacheMixin"),
                        "stannum.goetyOwnerCache", p ->
                        matchesBody(p, "com.Polarice3.Goety.common.entities.projectiles.SpellEntity", "getOwner,setOwnerId",
                                        "2203ef2fc936be77368485eb736ae0beafa35928596bd8c08752d48fccf3b1e4"));
    }
}
