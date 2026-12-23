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
import net.neoforged.neoforge.common.Tags;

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
        if (!(self instanceof Mob mobThis) || mobThis.level().isClientSide) {
            return;
        }
        if (!mobThis.hasEffect(GoetyEffects.WILD_RAGE)) {
            LivingEntity currentTarget = mobThis.getTarget();
            if (currentTarget instanceof IOwned ownedTarget) {
                LivingEntity myOwner = self.getTrueOwner();
                if (myOwner != null && ownedTarget.getTrueOwner() == myOwner) {
                    mobThis.setTarget(null);
                    if (mobThis.getLastHurtByMob() == ownedTarget) {
                        mobThis.setLastHurtByMob(null);
                    }
                }
                if (ownedTarget.getTrueOwner() == self) {
                    mobThis.setTarget(null);
                    if (mobThis.getLastHurtByMob() == ownedTarget) {
                        mobThis.setLastHurtByMob(null);
                    }
                }
                if (MobUtil.ownerStack(self, ownedTarget)) {
                    mobThis.setTarget(null);
                    if (mobThis.getLastHurtByMob() == ownedTarget) {
                        mobThis.setLastHurtByMob(null);
                    }
                }
            }
            LivingEntity myOwner = self.getTrueOwner();
            if (myOwner != null && mobThis.getLastHurtByMob() == myOwner) {
                mobThis.setLastHurtByMob(null);
            }
        }
        LivingEntity owner = self.getTrueOwner();
        if (owner != null) {
            self.ownerCheck();
            owner = self.getTrueOwner();
            if (owner instanceof Mob mobOwner) {
                if (mobOwner.getTarget() != null && mobThis.getTarget() == null) {
                    mobThis.setTarget(mobOwner.getTarget());
                }
                if (mobOwner instanceof Apostle apostle && mobThis.distanceTo(apostle) > 32.0F) {
                    self.teleportTowards(apostle);
                }
                if (mobOwner.getType().is(Tags.EntityTypes.BOSSES)
                        || mobOwner.getType().is(ModTags.EntityTypes.SUMMON_KILL)) {
                    if (mobOwner.isRemoved() || mobOwner.isDeadOrDying()) {
                        mobThis.kill();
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
                        || refreshedOwner.isRemoved()
                        || refreshedOwner.isDeadOrDying()
                        || !refreshedOwner.isAlive()) {
                    LivingEntity grandOwner = ownedOwner.getTrueOwner();
                    if (grandOwner != null) {
                        self.setTrueOwner(grandOwner);
                    } else if (!self.isHostile()
                            && !self.isNatural()
                            && !(ownedOwner instanceof Enemy)
                            && !ownedOwner.isHostile()) {
                        mobThis.kill();
                    }
                }
            }
            runGuardScanIfDue(self, mobThis);
            LivingEntity postTarget = mobThis.getTarget();
            if (postTarget != null) {
                if (self.isAllyWith(postTarget) || postTarget.isRemoved() || postTarget.isDeadOrDying()) {
                    mobThis.setTarget(null);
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
        LivingEntity currentTarget = mobThis.getTarget();
        if (currentTarget != null) {
            if (nullifyTarget(self, currentTarget) || currentTarget.isRemoved() || currentTarget.isDeadOrDying()) {
                mobThis.setTarget(null);
            }
        }
        LivingEntity owner = self.getTrueOwner();
        if (owner != null) {
            if (owner instanceof Mob mobOwner) {
                if (mobOwner.getTarget() != null && mobThis.getTarget() == null) {
                    mobThis.setTarget(mobOwner.getTarget());
                }
            }
            runGuardScanIfDue(self, mobThis);
        }
    }

    private static void runGuardScanIfDue(IOwned self, Mob mobThis) {
        if (Math.floorMod(mobThis.getId() + mobThis.tickCount, GUARD_SCAN_INTERVAL) != 0) {
            return;
        }
        double followRange = mobThis.getAttributeValue(Attributes.FOLLOW_RANGE);
        if (followRange <= 0.0D) {
            return;
        }
        AABB searchBox = mobThis.getBoundingBox().inflate(followRange);
        List<Mob> candidates = mobThis.level().getEntitiesOfClass(
                Mob.class,
                searchBox,
                mob1 -> mob1 != mobThis
                        && mob1.isAlive()
                        && (mob1.getTarget() != null || mob1.getLastHurtByMob() != null || mob1.getLastHurtMob() != null));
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
                    if (target.getLastHurtByMob() != null && mobThis.getLastHurtByMob() == null) {
                        target2 = target.getLastHurtByMob();
                    } else if (target.getLastHurtMob() != null && mobThis.getLastHurtMob() == null) {
                        target2 = target.getLastHurtMob();
                    }
                    if (target2 != null
                            && !MobUtil.areAllies(mobThis, target2)
                            && mobThis.canAttack(target2, TargetingConditions.DEFAULT)) {
                        mobThis.setTarget(target2);
                        mobThis.setLastHurtByMob(target2);
                        mobThis.setLastHurtMob(target2);
                    }
                } else {
                    LivingEntity targetEnemy = target.getTarget();
                    if (targetEnemy != null && self.isAllyWith(targetEnemy)) {
                        flag = true;
                    }
                }
            }
            if (target instanceof IOwned owned) {
                if (myOwner != owned.getTrueOwner() && target.getTarget() == myOwner) {
                    flag = true;
                }
            }
            if (flag) {
                if (mobThis.canAttack(target, TargetingConditions.DEFAULT)
                        && !MobUtil.areAllies(mobThis, target)
                        && !MobUtil.areAllies(myOwner, target)) {
                    mobThis.setTarget(target);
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
        return entity != null && entity.isAlive() && entity.hasEffect(GoetyEffects.STUNNED);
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
        ResourceLocation location = ResourceLocation.parse(dim);
        return ResourceKey.create(Registries.DIMENSION, location);
    }

    public static long updateServantChunkTicket(
            Mob mob,
            boolean shouldLoad,
            int radius,
            long ticketRemainingAfterDecrement,
            long currentTicketTime,
            long prevPackedChunk,
            LongConsumer ticketTimeSetter) {
        if (!(mob.level() instanceof ServerLevel serverLevel)) {
            return prevPackedChunk;
        }
        if (shouldLoad) {
            ChunkPos chunkPos = mob.chunkPosition();
            long packed = chunkPos.toLong();
            if (ticketRemainingAfterDecrement <= 0L || packed != prevPackedChunk) {
                BlockPos blockPos = mob.blockPosition();
                serverLevel.getChunkSource().addRegionTicket(ModTicketTypes.SERVANT, chunkPos, radius, blockPos);
                serverLevel.updateSleepingPlayerList();
                ticketTimeSetter.accept(ModTicketTypes.SERVANT.timeout() - 1L);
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
        if (level.isClientSide) {
            if (entityClass == LivingEntity.class) {
                // Client aiStep only uses LivingEntity.class(inflate 32) to clamp survival Player.abilities.flying!
                List<? extends Player> players = level.players();
                if (players.isEmpty()) {
                    return Collections.emptyList();
                }
                List<LivingEntity> result = null;
                for (int i = 0, size = players.size(); i < size; i++) {
                    Player p = players.get(i);
                    if (p != null && p.getBoundingBox().intersects(box)) {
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
        return level.getEntitiesOfClass(entityClass, box);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static List apostleFilteredScan(
            Apostle apostle,
            Level level,
            Class entityClass,
            AABB box,
            Predicate predicate) {
        if (entityClass == Player.class) {
            if (level.isClientSide) {
                // Fixes upstream bug scanning 513^3 (~26,000 chunk sections) every client tick!
                return Collections.emptyList();
            }
            List<? extends Player> levelPlayers = level.players();
            List<Player> matched = null;
            for (int i = 0, size = levelPlayers.size(); i < size; i++) {
                Player p = levelPlayers.get(i);
                if (p != null && p.getBoundingBox().intersects(box) && predicate.test(p) && !MobUtil.areAllies(apostle, p)) {
                    if (matched == null) {
                        matched = new ArrayList<>(2);
                    }
                    matched.add(p);
                }
            }
            if (matched != null) {
                return matched;
            }
            if (Math.floorMod(apostle.getId() + apostle.tickCount, APOSTLE_PLAYER_FALLBACK_INTERVAL) != 0) {
                return Collections.emptyList();
            }
            return level.getEntitiesOfClass(entityClass, box, predicate);
        }
        if (entityClass == Mob.class) {
            if (level.isClientSide || apostle.getTarget() != null) {
                return Collections.emptyList();
            }
            if (Math.floorMod(apostle.getId() + apostle.tickCount, APOSTLE_MOB_SCAN_INTERVAL) != 0) {
                return Collections.emptyList();
            }
            return level.getEntitiesOfClass(Mob.class, box, mob -> mob.getTarget() == apostle && predicate.test(mob));
        }
        return level.getEntitiesOfClass(entityClass, box, predicate);
    }

    public static CompletableFuture<Vec3> completeApostleTeleportSync(
            Apostle apostle,
            Supplier<Vec3> supplier,
            Entity towardsTarget) {
        Level level = apostle.level();
        MinecraftServer server = level != null ? level.getServer() : null;
        if (server == null || server.isSameThread()) {
            // Execute directly on server thread so Apostle.apostleRandom (LegacyRandomSource + ThreadingDetector)
            // never races across ForkJoinPool threads!
            return CompletableFuture.completedFuture(supplier.get());
        }
        // Defensive off-thread fallback using ThreadLocalRandom without touching LegacyRandomSource.
        ThreadLocalRandom tlr = ThreadLocalRandom.current();
        if (towardsTarget == null) {
            double d0 = apostle.getX() + (tlr.nextDouble() - 0.5D) * 32.0D;
            double d1 = apostle.getY() + (double) (tlr.nextInt(32) - 16);
            double d2 = apostle.getZ() + (tlr.nextDouble() - 0.5D) * 32.0D;
            return CompletableFuture.completedFuture(new Vec3(d0, d1, d2));
        }
        Vec3 vector3d = new Vec3(
                apostle.getX() - towardsTarget.getX(),
                apostle.getY(0.5D) - towardsTarget.getEyeY(),
                apostle.getZ() - towardsTarget.getZ()).normalize();
        double d1 = apostle.getX() + (tlr.nextDouble() - 0.5D) * 8.0D - vector3d.x * 16.0D;
        double d2 = apostle.getY() + (double) (tlr.nextInt(16) - 8) - vector3d.y * 16.0D;
        double d3 = apostle.getZ() + (tlr.nextDouble() - 0.5D) * 8.0D - vector3d.z * 16.0D;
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
