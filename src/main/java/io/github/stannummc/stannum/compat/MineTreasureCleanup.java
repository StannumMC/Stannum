package io.github.stannummc.stannum.compat;

import io.github.stannummc.stannum.engine.StannumMixinEngine;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;

import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Server-safe cleanup and orphan self-healing for Mine Treasure ({@code mr_mine_treasure}) chest skin entities.
 *
 * <p>Mine Treasure spawns a vanilla {@code minecraft:barrel} overlaid with an intangible {@link Display.ItemDisplay}
 * skin (plus an optional legendary {@link Display.TextDisplay} passenger) and a marker {@link AreaEffectCloud}.
 * When Lootr converts the barrel into {@code lootr:lootr_barrel} or when the barrel is removed without dropping an
 * in-place vanilla barrel item, Mine Treasure's datapack raycast cleanup does not fire and leaves floating skins.
 *
 * <p>Safety invariants:
 * <ul>
 *     <li>Never modifies blocks, block entities, container inventories, or Lootr loot tables.</li>
 *     <li>Never force-loads chunks ({@link ServerChunkCache#m_7131_(int, int)} + build-height check).</li>
 *     <li>Never deletes synchronously inside {@code onRemove} so Lootr's same-tick barrel conversion completes cleanly.</li>
 *     <li>Triple-verifies Mine Treasure entity types, tags, and exact host-block coordinates before calling
 *         {@link Entity#m_146870_()} ({@code discard()}).</li>
 *     <li>Holds only weak references to levels and entities and trips a permanent circuit breaker via
 *         {@link OptimizationWarnings#fallback(String, String, Throwable)} on any unexpected {@link Throwable}.</li>
 * </ul>
 */
public final class MineTreasureCleanup {
    public static final String PROPERTY = "stannum.mineTreasureCleanup";
    public static final String OPTIMIZATION = "mineTreasureCleanup";
    public static final String LOOTR_BARREL_CLASS_NAME = "noobanidus.mods.lootr.block.LootrBarrelBlock";

    static final String TAG_SKIN = "mt.skin";
    static final String TAG_MARKER = "mt.marker";
    static final String TAG_ENTITY = "mt.entity";
    static final String TAG_COM = "mt.com";
    static final String TAG_RARE = "mt.rare";
    static final String TAG_EPIC = "mt.epic";
    static final String TAG_LEG = "mt.leg";

    /**
     * Exact host-block Y delta for all 368 Mine Treasure skin summons:
     * marker clouds spawn at {@code (bx + 0.5, by + 0.5, bz + 0.5)} and skins spawn at {@code ~ ~0.525..0.575 ~}
     * ({@code by + 1.025..1.075}), so {@code floor(y - 0.55) == by} with >= 0.475 block margin on both sides.
     */
    static final double SKIN_HOST_Y_OFFSET = 0.55D;
    static final double HOST_QUERY_TOP_Y = 1.35D;
    static final int MAX_PENDING_PER_LEVEL = 2048;
    static final int MAX_DRAIN_PER_TICK = 128;
    static final int MAX_TRACKED_PER_LEVEL = 4096;
    static final int MAX_ORPHAN_CHECKS_PER_TICK = 64;
    static final int ORPHAN_SWEEP_INTERVAL_TICKS = 20;
    static final int ORPHAN_GRACE_TICKS = 10;

    private static final boolean ENABLED = Boolean.parseBoolean(System.getProperty(PROPERTY, "true"));
    private static final Object LOCK = new Object();
    private static final Map<ServerLevel, ArrayDeque<PendingRemoval>> PENDING_REMOVALS = new WeakHashMap<>();
    private static final Map<ServerLevel, LevelSkinTracker> TRACKED_SKINS = new WeakHashMap<>();

    private static volatile boolean disabled;
    private static volatile boolean registered;
    private static volatile boolean lootrClassResolved;
    private static volatile Class<?> lootrBarrelClass;
    private static int orphanSweepCounter;
    private static int nextOrphanSweepLevel;

    private record PendingRemoval(long packedPos, long readyGameTime) {}
    private record DrainedRemoval(ServerLevel level, long packedPos) {}
    private record TrackedSkinCandidate(ServerLevel level, Display.ItemDisplay skin) {}

    private static final class IdentityWeakKey extends WeakReference<Display.ItemDisplay> {
        private final int identityHash;

        IdentityWeakKey(Display.ItemDisplay referent, ReferenceQueue<Display.ItemDisplay> queue) {
            super(referent, queue);
            this.identityHash = System.identityHashCode(referent);
        }

        @Override
        public int hashCode() {
            return identityHash;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }
            if (!(other instanceof IdentityWeakKey that)) {
                return false;
            }
            Display.ItemDisplay mine = this.get();
            return mine != null && mine == that.get();
        }
    }

    private static final class LevelSkinTracker {
        // Holds Display.ItemDisplay strictly via WeakReference (identity-based, immune to Entity.id collisions).
        final ReferenceQueue<Display.ItemDisplay> clearedQueue = new ReferenceQueue<>();
        final Set<IdentityWeakKey> membership = new HashSet<>();
        final ArrayDeque<IdentityWeakKey> ring = new ArrayDeque<>();

        void expungeCleared() {
            Reference<? extends Display.ItemDisplay> ref;
            while ((ref = clearedQueue.poll()) != null) {
                membership.remove(ref);
            }
        }

        void add(Display.ItemDisplay skin) {
            expungeCleared();
            if (membership.size() >= MAX_TRACKED_PER_LEVEL) {
                compact();
                if (membership.size() >= MAX_TRACKED_PER_LEVEL) {
                    return;
                }
            }
            IdentityWeakKey key = new IdentityWeakKey(skin, clearedQueue);
            if (membership.add(key)) {
                ring.addLast(key);
                if (ring.size() > MAX_TRACKED_PER_LEVEL * 2) {
                    compact();
                }
            }
        }

        void remove(Display.ItemDisplay skin) {
            expungeCleared();
            membership.remove(new IdentityWeakKey(skin, null));
        }

        boolean isEmpty() {
            expungeCleared();
            return membership.isEmpty() && ring.isEmpty();
        }

        void compact() {
            expungeCleared();
            Iterator<IdentityWeakKey> it = ring.iterator();
            while (it.hasNext()) {
                IdentityWeakKey key = it.next();
                Display.ItemDisplay entity = key.get();
                if (entity == null || !membership.contains(key)) {
                    it.remove();
                }
            }
        }
    }

    private MineTreasureCleanup() {}

    public static boolean isEnabled() {
        return ENABLED && !disabled;
    }

    public static void register(StannumMixinEngine.Evaluation engine) {
        if (!isEnabled() || engine == null) {
            return;
        }
        try {
            if (!engine.containsMixin("MineTreasureBarrelRemoveMixin")
                    && !engine.containsMixin("MineTreasureLootrBarrelRemoveMixin")) {
                return;
            }
            synchronized (LOCK) {
                if (registered || disabled) {
                    return;
                }
                registered = true;
            }
            MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, MineTreasureCleanup::onServerTick);
            MinecraftForge.EVENT_BUS.addListener(MineTreasureCleanup::onEntityJoin);
            MinecraftForge.EVENT_BUS.addListener(MineTreasureCleanup::onEntityLeave);
            MinecraftForge.EVENT_BUS.addListener(MineTreasureCleanup::onLevelUnload);
            MinecraftForge.EVENT_BUS.addListener(MineTreasureCleanup::onServerStopped);
        } catch (Throwable failure) {
            tripCircuitBreaker("register", failure);
        }
    }

    public static void onBarrelRemoved(BlockState oldState, Level level, BlockPos pos, BlockState newState) {
        if (!isEnabled()) {
            return;
        }
        try {
            if (level == null || level.f_46443_ || !(level instanceof ServerLevel serverLevel)
                    || pos == null || oldState == null || newState == null) {
                return;
            }
            Block oldBlock = oldState.m_60734_();
            Block newBlock = newState.m_60734_();
            if (oldBlock == newBlock || !isBarrelBlock(oldBlock) || isBarrelBlock(newBlock)) {
                return;
            }
            long readyGameTime = serverLevel.m_46467_() + 1L;
            long packedPos = pos.m_121878_();
            synchronized (LOCK) {
                if (disabled) {
                    return;
                }
                ArrayDeque<PendingRemoval> queue = PENDING_REMOVALS.computeIfAbsent(
                        serverLevel, ignored -> new ArrayDeque<>());
                PendingRemoval tail = queue.peekLast();
                if (tail != null && tail.packedPos == packedPos && tail.readyGameTime == readyGameTime) {
                    return;
                }
                while (queue.size() >= MAX_PENDING_PER_LEVEL) {
                    queue.pollFirst();
                }
                queue.addLast(new PendingRemoval(packedPos, readyGameTime));
            }
        } catch (Throwable failure) {
            tripCircuitBreaker("onBarrelRemoved", failure);
        }
    }

    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (!isEnabled() || event == null) {
            return;
        }
        try {
            Level level = event.getLevel();
            if (level == null || level.f_46443_ || !(level instanceof ServerLevel serverLevel)) {
                return;
            }
            Entity entity = event.getEntity();
            if (!isMineTreasureSkin(entity)) {
                return;
            }
            synchronized (LOCK) {
                if (disabled) {
                    return;
                }
                TRACKED_SKINS.computeIfAbsent(serverLevel, ignored -> new LevelSkinTracker())
                        .add((Display.ItemDisplay) entity);
            }
        } catch (Throwable failure) {
            tripCircuitBreaker("onEntityJoin", failure);
        }
    }

    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (!isEnabled() || event == null) {
            return;
        }
        try {
            Level level = event.getLevel();
            if (level == null || level.f_46443_ || !(level instanceof ServerLevel serverLevel)) {
                return;
            }
            Entity entity = event.getEntity();
            if (!(entity instanceof Display.ItemDisplay skin)) {
                return;
            }
            untrackSkin(serverLevel, skin);
        } catch (Throwable failure) {
            tripCircuitBreaker("onEntityLeave", failure);
        }
    }

    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (!isEnabled() || event == null || event.phase != TickEvent.Phase.END) {
            return;
        }
        try {
            MinecraftServer server = event.getServer();
            drainPendingRemovals(server);
            sweepOrphanedSkinsIfDue(server);
        } catch (Throwable failure) {
            tripCircuitBreaker("onServerTick", failure);
        }
    }

    public static void onLevelUnload(LevelEvent.Unload event) {
        if (!ENABLED || event == null) {
            return;
        }
        try {
            if (event.getLevel() instanceof ServerLevel serverLevel) {
                synchronized (LOCK) {
                    PENDING_REMOVALS.remove(serverLevel);
                    TRACKED_SKINS.remove(serverLevel);
                }
            }
        } catch (Throwable failure) {
            tripCircuitBreaker("onLevelUnload", failure);
        }
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        if (!ENABLED) {
            return;
        }
        try {
            synchronized (LOCK) {
                PENDING_REMOVALS.clear();
                TRACKED_SKINS.clear();
                orphanSweepCounter = 0;
                nextOrphanSweepLevel = 0;
            }
        } catch (Throwable failure) {
            tripCircuitBreaker("onServerStopped", failure);
        }
    }

    private static void drainPendingRemovals(MinecraftServer server) {
        List<DrainedRemoval> batch = null;
        synchronized (LOCK) {
            if (PENDING_REMOVALS.isEmpty()) {
                return;
            }
            Iterator<Map.Entry<ServerLevel, ArrayDeque<PendingRemoval>>> it = PENDING_REMOVALS.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<ServerLevel, ArrayDeque<PendingRemoval>> entry = it.next();
                ServerLevel level = entry.getKey();
                ArrayDeque<PendingRemoval> queue = entry.getValue();
                if (level == null || queue == null || queue.isEmpty()) {
                    it.remove();
                    continue;
                }
                if (!matchesServer(level, server)) {
                    continue;
                }
                long gameTime = level.m_46467_();
                int drainedForLevel = 0;
                while (drainedForLevel < MAX_DRAIN_PER_TICK) {
                    PendingRemoval head = queue.peekFirst();
                    if (head == null || gameTime < head.readyGameTime) {
                        break;
                    }
                    queue.pollFirst();
                    if (batch == null) {
                        batch = new ArrayList<>();
                    }
                    batch.add(new DrainedRemoval(level, head.packedPos));
                    drainedForLevel++;
                }
                if (queue.isEmpty()) {
                    it.remove();
                }
            }
        }
        if (batch == null) {
            return;
        }
        for (DrainedRemoval item : batch) {
            if (disabled) {
                return;
            }
            BlockPos pos = BlockPos.m_122022_(item.packedPos);
            ServerLevel level = item.level;
            if (!isLoadedAndInBounds(level, pos)) {
                continue;
            }
            Block currentBlock = level.m_8055_(pos).m_60734_();
            if (isBarrelBlock(currentBlock)) {
                continue;
            }
            cleanupHostBlock(level, pos);
        }
    }

    private static void sweepOrphanedSkinsIfDue(MinecraftServer server) {
        List<TrackedSkinCandidate> batch = null;
        synchronized (LOCK) {
            if (TRACKED_SKINS.isEmpty()) {
                orphanSweepCounter = 0;
                nextOrphanSweepLevel = 0;
                return;
            }
            orphanSweepCounter++;
            if (orphanSweepCounter < ORPHAN_SWEEP_INTERVAL_TICKS) {
                return;
            }
            orphanSweepCounter = 0;
            int collected = 0;
            List<ServerLevel> levels = new ArrayList<>(TRACKED_SKINS.keySet());
            int levelCount = levels.size();
            if (levelCount == 0) {
                nextOrphanSweepLevel = 0;
                return;
            }
            int levelIndex = nextOrphanSweepLevel % levelCount;
            nextOrphanSweepLevel = (levelIndex + 1) % levelCount;
            for (int i = 0; i < levelCount && collected < MAX_ORPHAN_CHECKS_PER_TICK; i++) {
                ServerLevel level = levels.get(levelIndex);
                levelIndex = (levelIndex + 1) % levelCount;
                LevelSkinTracker tracker = TRACKED_SKINS.get(level);
                if (tracker == null || tracker.isEmpty()) {
                    TRACKED_SKINS.remove(level);
                    continue;
                }
                if (!matchesServer(level, server)) {
                    continue;
                }
                tracker.expungeCleared();
                int scanLimit = tracker.ring.size();
                int scanned = 0;
                while (scanned < scanLimit && collected < MAX_ORPHAN_CHECKS_PER_TICK && !tracker.ring.isEmpty()) {
                    scanned++;
                    IdentityWeakKey key = tracker.ring.pollFirst();
                    if (key == null) {
                        break;
                    }
                    Display.ItemDisplay skin = key.get();
                    if (skin == null) {
                        tracker.membership.remove(key);
                        continue;
                    }
                    if (!tracker.membership.contains(key)) {
                        continue;
                    }
                    if (skin.m_213877_() || skin.m_9236_() != level) {
                        tracker.membership.remove(key);
                        continue;
                    }
                    tracker.ring.addLast(key);
                    if (batch == null) {
                        batch = new ArrayList<>();
                    }
                    batch.add(new TrackedSkinCandidate(level, skin));
                    collected++;
                }
                if (tracker.isEmpty()) {
                    TRACKED_SKINS.remove(level);
                }
            }
        }
        if (batch == null) {
            return;
        }
        for (TrackedSkinCandidate candidate : batch) {
            if (disabled) {
                return;
            }
            ServerLevel level = candidate.level;
            Display.ItemDisplay skin = candidate.skin;
            if (skin.m_213877_() || skin.m_9236_() != level) {
                untrackSkin(level, skin);
                continue;
            }
            if (skin.f_19797_ < ORPHAN_GRACE_TICKS) {
                continue;
            }
            if (!isMineTreasureSkin(skin)) {
                untrackSkin(level, skin);
                continue;
            }
            BlockPos hostPos = hostPosForSkin(skin);
            if (!isLoadedAndInBounds(level, hostPos)) {
                continue;
            }
            Block hostBlock = level.m_8055_(hostPos).m_60734_();
            if (isBarrelBlock(hostBlock)) {
                continue;
            }
            discardVerifiedSkinAndPassengers(skin);
            untrackSkin(level, skin);
            discardVerifiedMarkerCloudsAt(level, hostPos);
        }
    }

    private static void cleanupHostBlock(ServerLevel level, BlockPos pos) {
        AABB queryBox = hostQueryBox(pos);
        List<Display.ItemDisplay> skins = level.m_6443_(
                Display.ItemDisplay.class, queryBox, MineTreasureCleanup::isMineTreasureSkin);
        if (skins != null) {
            for (Display.ItemDisplay skin : skins) {
                if (skin != null && hostPosForSkin(skin).equals(pos)) {
                    discardVerifiedSkinAndPassengers(skin);
                    untrackSkin(level, skin);
                }
            }
        }
        discardVerifiedMarkerCloudsAt(level, pos, queryBox);
    }

    private static void discardVerifiedMarkerCloudsAt(ServerLevel level, BlockPos pos) {
        discardVerifiedMarkerCloudsAt(level, pos, hostQueryBox(pos));
    }

    private static void discardVerifiedMarkerCloudsAt(ServerLevel level, BlockPos pos, AABB queryBox) {
        List<AreaEffectCloud> clouds = level.m_6443_(
                AreaEffectCloud.class, queryBox, MineTreasureCleanup::isMineTreasureMarkerCloud);
        if (clouds == null) {
            return;
        }
        for (AreaEffectCloud cloud : clouds) {
            if (cloud != null && blockPosForCloud(cloud).equals(pos)) {
                discardEntitySafely(cloud);
            }
        }
    }

    private static void discardVerifiedSkinAndPassengers(Display.ItemDisplay skin) {
        List<Entity> passengers = skin.m_20197_();
        if (passengers != null && !passengers.isEmpty()) {
            List<Entity> copy = new ArrayList<>(passengers);
            for (Entity passenger : copy) {
                if (isMineTreasurePassengerLabel(passenger)) {
                    discardEntitySafely(passenger);
                }
            }
        }
        discardEntitySafely(skin);
    }

    private static void discardEntitySafely(Entity entity) {
        if (entity != null && !entity.m_213877_()) {
            entity.m_146870_();
        }
    }

    private static void untrackSkin(ServerLevel level, Display.ItemDisplay skin) {
        synchronized (LOCK) {
            LevelSkinTracker tracker = TRACKED_SKINS.get(level);
            if (tracker != null) {
                tracker.remove(skin);
                if (tracker.isEmpty()) {
                    TRACKED_SKINS.remove(level);
                }
            }
        }
    }

    private static boolean matchesServer(ServerLevel level, MinecraftServer server) {
        if (server == null) {
            return true;
        }
        MinecraftServer levelServer = level.m_7654_();
        return levelServer == null || levelServer == server;
    }

    static boolean isLoadedAndInBounds(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null || level.m_151570_(pos)) {
            return false;
        }
        ServerChunkCache chunkSource = level.m_7726_();
        if (chunkSource == null) {
            return false;
        }
        return chunkSource.m_7131_(pos.m_123341_() >> 4, pos.m_123343_() >> 4) != null;
    }

    static boolean isBarrelBlock(Block block) {
        if (block == null) {
            return false;
        }
        if (block instanceof BarrelBlock) {
            return true;
        }
        try {
            Class<?> lootrClass = resolveOptionalLootrBarrelClass();
            return lootrClass != null && lootrClass.isInstance(block);
        } catch (Throwable failure) {
            OptimizationWarnings.fallback(OPTIMIZATION + ".lootrBridge", LOOTR_BARREL_CLASS_NAME, failure);
            return false;
        }
    }

    private static Class<?> resolveOptionalLootrBarrelClass() {
        if (lootrClassResolved) {
            return lootrBarrelClass;
        }
        synchronized (MineTreasureCleanup.class) {
            if (lootrClassResolved) {
                return lootrBarrelClass;
            }
            try {
                lootrBarrelClass = Class.forName(
                        LOOTR_BARREL_CLASS_NAME, false, MineTreasureCleanup.class.getClassLoader());
            } catch (ClassNotFoundException ignored) {
                lootrBarrelClass = null;
            } catch (Throwable failure) {
                lootrBarrelClass = null;
                OptimizationWarnings.fallback(OPTIMIZATION + ".lootrBridge", LOOTR_BARREL_CLASS_NAME, failure);
            } finally {
                lootrClassResolved = true;
            }
            return lootrBarrelClass;
        }
    }

    static boolean isMineTreasureSkin(Entity entity) {
        if (!(entity instanceof Display.ItemDisplay)) {
            return false;
        }
        Set<String> tags = entity.m_19880_();
        if (tags == null || tags.size() < 3) {
            return false;
        }
        return tags.contains(TAG_SKIN) && tags.contains(TAG_MARKER) && tags.contains(TAG_ENTITY);
    }

    static boolean isMineTreasurePassengerLabel(Entity entity) {
        if (!(entity instanceof Display.TextDisplay)) {
            return false;
        }
        Set<String> tags = entity.m_19880_();
        return tags != null && tags.contains(TAG_MARKER);
    }

    static boolean isMineTreasureMarkerCloud(Entity entity) {
        if (!(entity instanceof AreaEffectCloud)) {
            return false;
        }
        Set<String> tags = entity.m_19880_();
        if (tags == null || tags.size() < 3) {
            return false;
        }
        if (!tags.contains(TAG_MARKER) || !tags.contains(TAG_ENTITY)) {
            return false;
        }
        return tags.contains(TAG_COM)
                || tags.contains(TAG_RARE)
                || tags.contains(TAG_EPIC)
                || tags.contains(TAG_LEG);
    }

    static BlockPos hostPosForSkin(Entity skin) {
        return BlockPos.m_274561_(skin.m_20185_(), skin.m_20186_() - SKIN_HOST_Y_OFFSET, skin.m_20189_());
    }

    static BlockPos blockPosForCloud(Entity cloud) {
        return BlockPos.m_274561_(cloud.m_20185_(), cloud.m_20186_(), cloud.m_20189_());
    }

    static AABB hostQueryBox(BlockPos pos) {
        int bx = pos.m_123341_();
        int by = pos.m_123342_();
        int bz = pos.m_123343_();
        return new AABB(bx, by, bz, bx + 1.0D, by + HOST_QUERY_TOP_Y, bz + 1.0D);
    }

    private static void tripCircuitBreaker(String target, Throwable failure) {
        disabled = true;
        clearAllStateQuietly();
        OptimizationWarnings.fallback(OPTIMIZATION, target, failure);
    }

    private static void clearAllStateQuietly() {
        try {
            synchronized (LOCK) {
                PENDING_REMOVALS.clear();
                TRACKED_SKINS.clear();
                orphanSweepCounter = 0;
                nextOrphanSweepLevel = 0;
            }
        } catch (Throwable ignored) {
        }
    }

    // Package-private test helpers (never called at runtime)
    static void resetForTest() {
        disabled = false;
        registered = false;
        lootrClassResolved = false;
        lootrBarrelClass = null;
        clearAllStateQuietly();
    }

    static boolean isDisabledForTest() {
        return disabled;
    }

    static int pendingCountForTest(ServerLevel level) {
        synchronized (LOCK) {
            ArrayDeque<PendingRemoval> queue = PENDING_REMOVALS.get(level);
            return queue == null ? 0 : queue.size();
        }
    }

    static int trackedCountForTest(ServerLevel level) {
        synchronized (LOCK) {
            LevelSkinTracker tracker = TRACKED_SKINS.get(level);
            return tracker == null ? 0 : tracker.membership.size();
        }
    }

    static int totalTrackedLevelsForTest() {
        synchronized (LOCK) {
            return PENDING_REMOVALS.size() + TRACKED_SKINS.size();
        }
    }
}
