package io.github.stannummc.stannum.compat.goety.entity;

import com.Polarice3.Goety.api.entities.IOwned;
import com.Polarice3.Goety.common.effects.GoetyEffects;
import com.Polarice3.Goety.common.entities.boss.Apostle;
import com.Polarice3.Goety.config.MainConfig;
import com.Polarice3.Goety.init.ModTags;
import com.Polarice3.Goety.utils.MobUtil;
import com.Polarice3.Goety.utils.ModTicketTypes;
import com.Polarice3.Goety.utils.ServantUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;
import java.util.function.Supplier;

public final class GoetyServantHelper {
    public static final long NO_CHUNK_TICKET = Long.MIN_VALUE;
    private static final int GUARD_SCAN_INTERVAL = 5;
    private static final int APOSTLE_PLAYER_FALLBACK_INTERVAL = 10;
    private static final int APOSTLE_MOB_SCAN_INTERVAL = 5;

    private static final MethodHandle MH_GET_PACIFY_TICK;
    private static final MethodHandle MH_IS_STUNNED;
    private static final MethodHandle MH_NULLIFY_TARGET;

    static {
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        MethodHandle pacify = null;
        MethodHandle stunned = null;
        MethodHandle nullify = null;
        try {
            pacify = lookup.findVirtual(IOwned.class, "getPacifyTick", MethodType.methodType(int.class));
        } catch (Throwable ignored) {
        }
        try {
            Class<?> stunnedClass = Class.forName(
                    "com.Polarice3.Goety.common.events.StunnedEvents",
                    false,
                    IOwned.class.getClassLoader());
            stunned = lookup.findStatic(
                    stunnedClass,
                    "isStunned",
                    MethodType.methodType(boolean.class, LivingEntity.class));
        } catch (Throwable ignored) {
        }
        try {
            nullify = lookup.findStatic(
                    ServantUtil.class,
                    "nullifyTarget",
                    MethodType.methodType(boolean.class, IOwned.class, LivingEntity.class));
        } catch (Throwable ignored) {
        }
        MH_GET_PACIFY_TICK = pacify;
        MH_IS_STUNNED = stunned;
        MH_NULLIFY_TARGET = nullify;
    }

    private GoetyServantHelper() {
    }

    /**
     * Exact replacement for Goety 2.5.49.3 {@code IOwned#ownedTick()} with staggered 5-tick
     * passive guard scanning and O(1) candidate threat pre-filtering.
     */
    public static void ownedTickLegacy(IOwned self) {
        if (!(self instanceof Mob mobThis) || mobThis.m_9236_().f_46443_) {
            return;
        }
        if (!mobThis.m_21023_(GoetyEffects.WILD_RAGE.get())) {
            LivingEntity currentTarget = mobThis.m_5448_();
            if (currentTarget instanceof IOwned ownedTarget) {
                LivingEntity myOwner = self.getTrueOwner();
                if (myOwner != null && ownedTarget.getTrueOwner() == myOwner) {
                    mobThis.m_6710_(null);
                    if (mobThis.m_21188_() == ownedTarget) {
                        mobThis.m_6703_(null);
                    }
                }
                if (ownedTarget.getTrueOwner() == self) {
                    mobThis.m_6710_(null);
                    if (mobThis.m_21188_() == ownedTarget) {
                        mobThis.m_6703_(null);
                    }
                }
                if (MobUtil.ownerStack(self, ownedTarget)) {
                    mobThis.m_6710_(null);
                    if (mobThis.m_21188_() == ownedTarget) {
                        mobThis.m_6703_(null);
                    }
                }
            }
            LivingEntity myOwner = self.getTrueOwner();
            if (myOwner != null && mobThis.m_21188_() == myOwner) {
                mobThis.m_6703_(null);
            }
        }
        LivingEntity owner = self.getTrueOwner();
        if (owner != null) {
            self.ownerCheck();
            owner = self.getTrueOwner();
            if (owner instanceof Mob mobOwner) {
                if (mobOwner.m_5448_() != null && mobThis.m_5448_() == null) {
                    mobThis.m_6710_(mobOwner.m_5448_());
                }
                if (mobOwner instanceof Apostle apostle && mobThis.m_20270_(apostle) > 32.0F) {
                    self.teleportTowards(apostle);
                }
                if (mobOwner.m_6095_().m_204039_(Tags.EntityTypes.BOSSES)
                        || mobOwner.m_6095_().m_204039_(ModTags.EntityTypes.SUMMON_KILL)) {
                    if (mobOwner.m_213877_() || mobOwner.m_21224_()) {
                        mobThis.m_6074_();
                    }
                }
            }
            owner = self.getTrueOwner();
            if (owner instanceof IOwned ownedOwner) {
                try {
                    if (ownedOwner.getHasSummonCheck() <= 0) {
                        ownedOwner.setHasSummonCheck(2);
                    }
                } catch (NullPointerException ignored) {
                }
                LivingEntity refreshedOwner = self.getTrueOwner();
                if (refreshedOwner == null
                        || refreshedOwner.m_213877_()
                        || refreshedOwner.m_21224_()
                        || !refreshedOwner.m_6084_()) {
                    LivingEntity grandOwner = ownedOwner.getTrueOwner();
                    if (grandOwner != null) {
                        self.setTrueOwner(grandOwner);
                    } else if (!self.isHostile()
                            && !self.isNatural()
                            && !(ownedOwner instanceof Enemy)
                            && !ownedOwner.isHostile()) {
                        mobThis.m_6074_();
                    }
                }
            }
            runGuardScanIfDue(self, mobThis);
            LivingEntity postTarget = mobThis.m_5448_();
            if (postTarget != null) {
                if (self.isAllyWith(postTarget) || postTarget.m_213877_() || postTarget.m_21224_()) {
                    mobThis.m_6710_(null);
                }
            }
        }
        self.mobSense();
        if (self.hasLifespan()) {
            self.setLifespan(self.getLifespan() - 1);
            if (self.getLifespan() <= 1) {
                self.lifeSpanDamage();
            }
        }
        if (self.getHasSummonCheck() > 0) {
            self.setHasSummonCheck(self.getHasSummonCheck() - 1);
        }
        if (self.getRevivingTime() > 0) {
            self.reviveTick();
            self.setRevivingTime(self.getRevivingTime() - 1);
        }
    }

    /**
     * Exact replacement for Goety 2.5.60.6 {@code IOwned#targetingTick()} with staggered 5-tick
     * passive guard scanning and O(1) candidate threat pre-filtering.
     */
    public static void targetingTickModern(IOwned self) {
        if (getPacifyTick(self) > 0) {
            return;
        }
        if (!(self instanceof Mob mobThis) || isStunned(mobThis)) {
            return;
        }
        LivingEntity currentTarget = mobThis.m_5448_();
        if (currentTarget != null) {
            if (nullifyTarget(self, currentTarget) || currentTarget.m_213877_() || currentTarget.m_21224_()) {
                mobThis.m_6710_(null);
            }
        }
        LivingEntity owner = self.getTrueOwner();
        if (owner != null) {
            if (owner instanceof Mob mobOwner) {
                if (mobOwner.m_5448_() != null && mobThis.m_5448_() == null) {
                    mobThis.m_6710_(mobOwner.m_5448_());
                }
            }
            runGuardScanIfDue(self, mobThis);
        }
    }

    private static void runGuardScanIfDue(IOwned self, Mob mobThis) {
        if (Math.floorMod(mobThis.m_19879_() + mobThis.f_19797_, GUARD_SCAN_INTERVAL) != 0) {
            return;
        }
        double followRange = mobThis.m_21133_(Attributes.f_22277_);
        if (followRange <= 0.0D) {
            return;
        }
        AABB searchBox = mobThis.m_20191_().m_82400_(followRange);
        List<Mob> candidates = mobThis.m_9236_().m_6443_(
                Mob.class,
                searchBox,
                mob1 -> mob1 != mobThis
                        && mob1.m_6084_()
                        && (mob1.m_5448_() != null || mob1.m_21188_() != null || mob1.m_21214_() != null));
        if (candidates.isEmpty()) {
            return;
        }
        boolean goodwill = MainConfig.GoodwillServantGuard.get();
        LivingEntity myOwner = self.getTrueOwner();
        for (int i = 0, size = candidates.size(); i < size; i++) {
            Mob target = candidates.get(i);
            boolean flag = false;
            if (goodwill) {
                if (self.isAllyWith(target)) {
                    LivingEntity target2 = null;
                    if (target.m_21188_() != null && mobThis.m_21188_() == null) {
                        target2 = target.m_21188_();
                    } else if (target.m_21214_() != null && mobThis.m_21214_() == null) {
                        target2 = target.m_21214_();
                    }
                    if (target2 != null
                            && !MobUtil.areAllies(mobThis, target2)
                            && mobThis.m_21040_(target2, TargetingConditions.f_26872_)) {
                        mobThis.m_6710_(target2);
                        mobThis.m_6703_(target2);
                        mobThis.m_21335_(target2);
                    }
                } else {
                    LivingEntity targetEnemy = target.m_5448_();
                    if (targetEnemy != null && self.isAllyWith(targetEnemy)) {
                        flag = true;
                    }
                }
            }
            if (target instanceof IOwned owned) {
                if (myOwner != owned.getTrueOwner() && target.m_5448_() == myOwner) {
                    flag = true;
                }
            }
            if (flag) {
                if (mobThis.m_21040_(target, TargetingConditions.f_26872_)
                        && !MobUtil.areAllies(mobThis, target)
                        && !MobUtil.areAllies(myOwner, target)) {
                    mobThis.m_6710_(target);
                }
            }
        }
    }

    private static int getPacifyTick(IOwned self) {
        if (MH_GET_PACIFY_TICK != null) {
            try {
                return (int) MH_GET_PACIFY_TICK.invokeExact(self);
            } catch (Throwable ignored) {
            }
        }
        return 0;
    }

    private static boolean isStunned(LivingEntity entity) {
        if (MH_IS_STUNNED != null) {
            try {
                return (boolean) MH_IS_STUNNED.invokeExact(entity);
            } catch (Throwable ignored) {
            }
        }
        return entity != null && entity.m_6084_() && entity.m_21023_(GoetyEffects.STUNNED.get());
    }

    private static boolean nullifyTarget(IOwned self, LivingEntity target) {
        if (MH_NULLIFY_TARGET != null) {
            try {
                return (boolean) MH_NULLIFY_TARGET.invokeExact(self, target);
            } catch (Throwable ignored) {
            }
        }
        return self.isAllyWith(target);
    }

    public static ResourceKey<Level> resolveBoundLevel(
            String dim,
            String cachedDim,
            ResourceKey<Level> cachedKey) {
        if (dim != null && dim.equals(cachedDim) && cachedKey != null) {
            return cachedKey;
        }
        ResourceLocation location = new ResourceLocation(dim);
        return ResourceKey.m_135785_(Registries.f_256858_, location);
    }

    public static long updateServantChunkTicket(
            Mob mob,
            boolean shouldLoad,
            int radius,
            long ticketRemainingAfterDecrement,
            long currentTicketTime,
            long prevPackedChunk,
            LongConsumer ticketTimeSetter) {
        if (!(mob.m_9236_() instanceof ServerLevel serverLevel)) {
            return prevPackedChunk;
        }
        if (shouldLoad) {
            ChunkPos chunkPos = mob.m_146902_();
            long packed = chunkPos.m_45588_();
            if (ticketRemainingAfterDecrement <= 0L || packed != prevPackedChunk) {
                BlockPos blockPos = mob.m_20183_();
                serverLevel.m_7726_().m_8387_(ModTicketTypes.SERVANT, chunkPos, radius, blockPos);
                serverLevel.m_8878_();
                ticketTimeSetter.accept(ModTicketTypes.SERVANT.m_9469_() - 1L);
                return packed;
            }
            return prevPackedChunk;
        }
        if (currentTicketTime > 0L) {
            ticketTimeSetter.accept(0L);
        }
        return NO_CHUNK_TICKET;
    }

    @FunctionalInterface
    public interface LongConsumer {
        void accept(long value);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static List apostleLivingScan(Apostle apostle, Level level, Class entityClass, AABB box) {
        if (level.f_46443_) {
            if (entityClass == LivingEntity.class) {
                // Client aiStep only uses LivingEntity.class(inflate 32) to clamp survival Player.abilities.flying!
                List<? extends Player> players = level.m_6907_();
                if (players.isEmpty()) {
                    return Collections.emptyList();
                }
                List<LivingEntity> result = null;
                for (int i = 0, size = players.size(); i < size; i++) {
                    Player p = players.get(i);
                    if (p != null && p.m_20191_().m_82381_(box)) {
                        if (result == null) {
                            result = new ArrayList<>(2);
                        }
                        result.add(p);
                    }
                }
                return result != null ? result : Collections.emptyList();
            }
            return Collections.emptyList();
        }
        return level.m_45976_(entityClass, box);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static List apostleFilteredScan(
            Apostle apostle,
            Level level,
            Class entityClass,
            AABB box,
            Predicate predicate) {
        if (entityClass == Player.class) {
            if (level.f_46443_) {
                // Fixes upstream bug scanning 513^3 (~26,000 chunk sections) every client tick!
                return Collections.emptyList();
            }
            List<? extends Player> levelPlayers = level.m_6907_();
            List<Player> matched = null;
            for (int i = 0, size = levelPlayers.size(); i < size; i++) {
                Player p = levelPlayers.get(i);
                if (p != null && p.m_20191_().m_82381_(box) && predicate.test(p) && !MobUtil.areAllies(apostle, p)) {
                    if (matched == null) {
                        matched = new ArrayList<>(2);
                    }
                    matched.add(p);
                }
            }
            if (matched != null) {
                return matched;
            }
            if (Math.floorMod(apostle.m_19879_() + apostle.f_19797_, APOSTLE_PLAYER_FALLBACK_INTERVAL) != 0) {
                return Collections.emptyList();
            }
            return level.m_6443_(entityClass, box, predicate);
        }
        if (entityClass == Mob.class) {
            if (level.f_46443_ || apostle.m_5448_() != null) {
                return Collections.emptyList();
            }
            if (Math.floorMod(apostle.m_19879_() + apostle.f_19797_, APOSTLE_MOB_SCAN_INTERVAL) != 0) {
                return Collections.emptyList();
            }
            return level.m_6443_(Mob.class, box, mob -> mob.m_5448_() == apostle && predicate.test(mob));
        }
        return level.m_6443_(entityClass, box, predicate);
    }

    public static CompletableFuture<Vec3> completeApostleTeleportSync(
            Apostle apostle,
            Supplier<Vec3> supplier,
            Entity towardsTarget) {
        Level level = apostle.m_9236_();
        MinecraftServer server = level != null ? level.m_7654_() : null;
        if (server == null || server.m_18695_()) {
            // Execute directly on server thread so Apostle.apostleRandom (LegacyRandomSource + ThreadingDetector)
            // never races across ForkJoinPool threads!
            return CompletableFuture.completedFuture(supplier.get());
        }
        // Defensive off-thread fallback using ThreadLocalRandom without touching LegacyRandomSource.
        ThreadLocalRandom tlr = ThreadLocalRandom.current();
        if (towardsTarget == null) {
            double d0 = apostle.m_20185_() + (tlr.nextDouble() - 0.5D) * 32.0D;
            double d1 = apostle.m_20186_() + (double) (tlr.nextInt(32) - 16);
            double d2 = apostle.m_20189_() + (tlr.nextDouble() - 0.5D) * 32.0D;
            return CompletableFuture.completedFuture(new Vec3(d0, d1, d2));
        }
        Vec3 vector3d = new Vec3(
                apostle.m_20185_() - towardsTarget.m_20185_(),
                apostle.m_20227_(0.5D) - towardsTarget.m_20188_(),
                apostle.m_20189_() - towardsTarget.m_20189_()).m_82541_();
        double d1 = apostle.m_20185_() + (tlr.nextDouble() - 0.5D) * 8.0D - vector3d.f_82479_ * 16.0D;
        double d2 = apostle.m_20186_() + (double) (tlr.nextInt(16) - 8) - vector3d.f_82480_ * 16.0D;
        double d3 = apostle.m_20189_() + (tlr.nextDouble() - 0.5D) * 8.0D - vector3d.f_82481_ * 16.0D;
        return CompletableFuture.completedFuture(new Vec3(d1, d2, d3));
    }

    public static boolean shouldBroadcastBinaryState(
            int tickCount,
            byte stateEvent,
            byte lastStateEvent,
            int lastBroadcastTick) {
        if (stateEvent != lastStateEvent) {
            return true;
        }
        int elapsed = tickCount - lastBroadcastTick;
        return elapsed < 0 || elapsed >= 40;
    }
}
