package io.github.stannummc.stannum.engine;

import java.util.List;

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
        String vampireBat = "com.Polarice3.Goety.common.entities.neutral.VampireBat";
        String cyclone = "com.Polarice3.Goety.common.entities.projectiles.AbstractCyclone";
        String spellEntity = "com.Polarice3.Goety.common.entities.projectiles.SpellEntity";
        String servantUtil = "com.Polarice3.Goety.utils.ServantUtil";
        String raiderServant = "com.Polarice3.Goety.common.entities.ally.illager.raider.RaiderServant";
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
                .group(List.of(
                        "GoetyEntityOwnedCacheMixin",
                        "GoetyEntityAuxOwnerCacheMixin",
                        "GoetyEntitySpellOwnerCacheMixin"
                ), "stannum.goetyOwnerCache", p -> {
                    String efInternal = "com/Polarice3/Goety/utils/EntityFinder";
                    String get1 = "(Ljava/util/UUID;)Lnet/minecraft/world/entity/LivingEntity;";
                    String get2 = "(Lnet/minecraft/world/level/Level;Ljava/util/UUID;)Lnet/minecraft/world/entity/LivingEntity;";
                    return p.hasMethod(owned, "setOwnerId", "(Ljava/util/UUID;)V")
                            && p.methodCalls(owned, "getTrueOwner", "()Lnet/minecraft/world/entity/LivingEntity;",
                            efInternal, "getLivingEntityByUuiD", get2)
                            && p.hasMethod(spiderServant, "setOwnerId", "(Ljava/util/UUID;)V")
                            && p.methodCalls(spiderServant, "getTrueOwner", "()Lnet/minecraft/world/entity/LivingEntity;",
                            efInternal, "getLivingEntityByUuiD", get1)
                            && p.hasMethod(vampireBat, "setOwnerId", "(Ljava/util/UUID;)V")
                            && p.methodCalls(vampireBat, "getTrueOwner", "()Lnet/minecraft/world/entity/LivingEntity;",
                            efInternal, "getLivingEntityByUuiD", get1)
                            && p.hasMethod(cyclone, "setOwnerId", "(Ljava/util/UUID;)V")
                            && p.methodCalls(cyclone, "getTrueOwner", "()Lnet/minecraft/world/entity/LivingEntity;",
                            efInternal, "getLivingEntityByUuiD", get1)
                            && p.hasMethod(spellEntity, "setOwnerId", "(Ljava/util/UUID;)V")
                            && p.methodCalls(spellEntity, "m_269323_", "()Lnet/minecraft/world/entity/LivingEntity;",
                            efInternal, "getLivingEntityByUuiD", get1);
                })
                .mixin("GoetyServantGuardScanLegacyMixin", "stannum.goetyServantGuardScan", p ->
                        p.hasMethod(iOwned, "ownedTick", "()V")
                                && !p.hasMethod(iOwned, "targetingTick", "()V")
                                && !p.hasMethod(owned, "ownedTick", "()V")
                                && !p.hasMethod(spiderServant, "ownedTick", "()V"))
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
                .mixin("GoetyServantRaiderBannerMixin", "stannum.goetyRaiderBannerCache", p ->
                        !p.hasField(raiderServant, "cachedBanner", "Lnet/minecraft/world/item/ItemStack;")
                                && p.hasMethod(raiderServant, "getLeaderBannerInstance", "()Lnet/minecraft/world/item/ItemStack;"))
                .mixin("GoetyBossApostleScanMixin", "stannum.goetyApostleScan", p ->
                        p.methodCalls(apostle, "m_8107_", "()V",
                                "net/minecraft/world/level/Level", "m_45976_",
                                "(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;")
                                && p.methodCalls(apostle, "m_8107_", "()V",
                                "net/minecraft/world/level/Level", "m_6443_", levelFilteredScanDesc)
                                && p.methodCalls(apostle, "m_8107_", "()V",
                                "net/minecraft/world/level/Level", "m_7605_", entityEventDesc))
                .mixin("GoetyBossApostleAsyncTeleportMixin", "stannum.goetyApostleAsyncTeleportFix", p ->
                        p.hasField(apostle, "pendingTeleportSearch", "Ljava/util/concurrent/CompletableFuture;")
                                && p.methodCalls(apostle, "teleport", "()V",
                                "java/util/concurrent/CompletableFuture", "supplyAsync",
                                "(Ljava/util/function/Supplier;)Ljava/util/concurrent/CompletableFuture;")
                                && p.methodCalls(apostle, "teleportTowards", "(Lnet/minecraft/world/entity/Entity;)V",
                                "java/util/concurrent/CompletableFuture", "supplyAsync",
                                "(Ljava/util/function/Supplier;)Ljava/util/concurrent/CompletableFuture;"))
                .mixin("GoetyBossObsidianMonolithMixin", "stannum.goetyObsidianMonolithScan", p ->
                        p.methodCalls(obsidianMonolith, "m_8107_", "()V",
                                "net/minecraft/world/level/Level", "m_6443_", levelFilteredScanDesc)
                                && p.methodCalls(obsidianMonolith, "ownerlessBehavior", "()V",
                                "net/minecraft/world/level/Level", "m_6443_", levelFilteredScanDesc))
                .mixin("GoetyBossObsidianMonolithModernMixin", "stannum.goetyObsidianMonolithScan", p ->
                        p.hasField(obsidianMonolith, "spawnMiniBossCool", "I")
                                && p.methodCalls(obsidianMonolith, "ownerlessBehavior", "()V",
                                "net/minecraft/server/level/ServerLevel", "m_45971_",
                                "(Ljava/lang/Class;Lnet/minecraft/world/entity/ai/targeting/TargetingConditions;"
                                        + "Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"))
                .group(List.of(
                        "GoetyBossGolemSyncMixin",
                        "GoetyBossMinisterSyncMixin"
                ), "stannum.goetyBossSyncDedup", p ->
                        p.methodCalls(graveGolem, "m_8119_", "()V", "net/minecraft/world/level/Level", "m_7605_", entityEventDesc)
                                && p.methodCalls(redstoneMonstrosity, "m_8119_", "()V", "net/minecraft/world/level/Level", "m_7605_", entityEventDesc)
                                && p.methodCalls(hostileMonstrosity, "m_8119_", "()V", "net/minecraft/world/level/Level", "m_7605_", entityEventDesc)
                                && p.methodCalls(minister, "m_8119_", "()V", "net/minecraft/server/level/ServerLevel", "m_7605_", entityEventDesc))
                .mixin("GoetyBossGraveMonstrosityMixin", "stannum.goetyBossSyncDedup", p ->
                        p.hasClass(graveMonstrosity)
                                && p.methodCalls(graveMonstrosity, "m_8119_", "()V", "net/minecraft/world/level/Level", "m_7605_", entityEventDesc)
                                && p.methodCalls(graveMonstrosity, "m_8119_", "()V", "net/minecraft/world/level/Level", "m_6443_", levelFilteredScanDesc))
                .group(List.of(
                        "GoetyEntityNecromancerCoolAccessMixin",
                        "GoetyAiNecromancerBaseGoalMixin",
                        "GoetyAiNecromancerSummonGoalsMixin"
                ), "stannum.goetyAiGoalPreconditions", p ->
                        p.hasField(necro, "spellCooldown", "I")
                                && p.hasField(necro + "$SummoningSpellGoal", "this$0",
                                "Lcom/Polarice3/Goety/common/entities/neutral/AbstractNecromancer;")
                                && p.hasMethod(necro + "$SummonZombieSpell", "m_8036_", "()Z")
                                && p.hasMethod("com.Polarice3.Goety.common.entities.neutral.DrownedNecromancer$SummonServantSpell", "m_8036_", "()Z")
                                && p.hasMethod("com.Polarice3.Goety.common.entities.neutral.AbstractWitherNecromancer$SummonServantSpell", "m_8036_", "()Z")
                                && p.hasMethod("com.Polarice3.Goety.common.entities.neutral.AbstractCairnNecromancer$SummonServantSpell", "m_8036_", "()Z")
                                && p.hasMethod("com.Polarice3.Goety.common.entities.neutral.AbstractMossyNecromancer$SummonServantSpell", "m_8036_", "()Z"))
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
                        if (!p.hasField(g, "this$0", apDesc) || !p.hasMethod(g, "m_8036_", "()Z")) {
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
                                && p.hasMethod(redstoneMonstrosity + "$SummonGoal", "m_8036_", "()Z")
                                && p.hasField(hostileMonstrosity + "$SummonGoal", "mob",
                                "Lcom/Polarice3/Goety/common/entities/hostile/illagers/HostileRedstoneMonstrosity;")
                                && p.hasMethod(hostileMonstrosity + "$SummonGoal", "m_8036_", "()Z")
                                && p.hasField(graveGolem + "$SummonGoal", "this$0",
                                "Lcom/Polarice3/Goety/common/entities/ally/undead/GraveGolem;")
                                && p.hasMethod(graveGolem + "$SummonGoal", "m_8036_", "()Z")
                                && p.hasField(blackBeast + "$SummonGoal", "this$0",
                                "Lcom/Polarice3/Goety/common/entities/ally/BlackBeast;")
                                && p.hasMethod(blackBeast + "$SummonGoal", "m_8036_", "()Z")
                                && p.hasField(broodMother + "$SummonSpiders", "this$0",
                                "Lcom/Polarice3/Goety/common/entities/neutral/AbstractBroodMother;")
                                && p.hasMethod(broodMother + "$SummonSpiders", "m_8036_", "()Z")
                                && p.hasField(wildfire + "$SummonBlazes", "this$0",
                                "Lcom/Polarice3/Goety/common/entities/neutral/Wildfire;")
                                && p.hasMethod(wildfire + "$SummonBlazes", "m_8036_", "()Z"));
    }
}
