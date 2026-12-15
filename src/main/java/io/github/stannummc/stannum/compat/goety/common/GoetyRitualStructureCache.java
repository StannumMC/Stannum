package io.github.stannummc.stannum.compat.goety.common;

import com.Polarice3.Goety.common.ritual.RitualChecker;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkSource;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Short-TTL (10-tick) ritual structure & {@link RitualChecker} cache + zero-allocation early-exit block scanner.
 * Cleared automatically on {@code LevelEvent.Unload}.
 */
public final class GoetyRitualStructureCache {

    public static final long TTL_TICKS = 10L;
    private static final int MAX_ENTRIES_PER_LEVEL = 4096;

    private static final Map<Level, ConcurrentHashMap<CacheKey, CacheEntry>> LEVEL_CACHE =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final ConcurrentHashMap<Class<?>, Boolean> STATELESS_PREDICATES = new ConcurrentHashMap<>();

    static {
        GoetyLevelCleanup.register(GoetyRitualStructureCache::clearLevel, GoetyRitualStructureCache::clearAll);
    }

    private GoetyRitualStructureCache() {
    }

    public static void clearLevel(LevelAccessor level) {
        if (level instanceof Level l) {
            ConcurrentHashMap<CacheKey, CacheEntry> map = LEVEL_CACHE.remove(l);
            if (map != null) {
                map.clear();
            }
        }
    }

    public static void clearAll() {
        synchronized (LEVEL_CACHE) {
            LEVEL_CACHE.clear();
        }
    }

    public static Boolean getCachedStructureResult(String craftType, Player player, BlockPos pos, Level level) {
        if (craftType == null || pos == null || level == null) {
            return null;
        }
        ConcurrentHashMap<CacheKey, CacheEntry> map = getLevelMap(level, false);
        if (map == null) {
            return null;
        }
        CacheKey key = new CacheKey(pos.m_121878_(), craftType, 0, 0, 0, -1, false);
        CacheEntry entry = map.get(key);
        if (entry == null) {
            return null;
        }
        long age = level.m_46467_() - entry.gameTime;
        if (age < 0L || age >= TTL_TICKS) {
            return null;
        }
        if (entry.valid || player == null) {
            return Boolean.valueOf(entry.valid);
        }
        // When invalid and player != null, allow RitualRequirements to emit the localized failure hint.
        return null;
    }

    public static void putStructureResult(String craftType, BlockPos pos, Level level, boolean valid) {
        if (craftType == null || pos == null || level == null) {
            return;
        }
        ConcurrentHashMap<CacheKey, CacheEntry> map = getLevelMap(level, true);
        if (map.size() >= MAX_ENTRIES_PER_LEVEL) {
            map.clear();
        }
        CacheKey key = new CacheKey(pos.m_121878_(), craftType, 0, 0, 0, -1, false);
        map.put(key, new CacheEntry(level.m_46467_(), valid));
    }

    public static boolean checkBlocksFast(RitualChecker checker) {
        if (checker == null) {
            return false;
        }
        int totalCount = checker.totalCount;
        if (totalCount <= 0) {
            return true;
        }
        Level level = checker.level;
        BlockPos origin = checker.initialPos;
        if (level == null || origin == null) {
            return false;
        }
        int rx = checker.xRange;
        int ry = checker.yRange;
        int rz = checker.zRange;
        if (rx < 0 || ry < 0 || rz < 0) {
            return false;
        }

        boolean exactClass = checker.getClass() == RitualChecker.class;
        Predicate<BlockState> predicate = checker.predicate;
        if (exactClass && predicate == null) {
            return false;
        }

        boolean cacheable = exactClass && isStatelessPredicate(predicate);
        long now = level.m_46467_();
        CacheKey key = null;
        if (cacheable) {
            key = new CacheKey(origin.m_121878_(), predicate.getClass(), rx, ry, rz, totalCount, false);
            ConcurrentHashMap<CacheKey, CacheEntry> map = getLevelMap(level, false);
            if (map != null) {
                CacheEntry entry = map.get(key);
                if (entry != null) {
                    long age = now - entry.gameTime;
                    if (age >= 0L && age < TTL_TICKS) {
                        return entry.valid;
                    }
                }
            }
        }

        boolean valid = exactClass
                ? scanStandardBlocks(level, origin, rx, ry, rz, totalCount, predicate)
                : scanCustomCheckerBlocks(checker, level, origin, rx, ry, rz, totalCount);

        if (cacheable) {
            ConcurrentHashMap<CacheKey, CacheEntry> map = getLevelMap(level, true);
            if (map.size() >= MAX_ENTRIES_PER_LEVEL) {
                map.clear();
            }
            map.put(key, new CacheEntry(now, valid));
        }
        return valid;
    }

    public static boolean checkBlocksModernFast(RitualChecker checker, boolean entityFlag) {
        if (!entityFlag) {
            return checkBlocksFast(checker);
        }
        if (checker == null) {
            return false;
        }
        int totalCount = checker.totalCount;
        if (totalCount <= 0) {
            return true;
        }
        Level level = checker.level;
        BlockPos origin = checker.initialPos;
        if (level == null || origin == null) {
            return false;
        }
        int rx = checker.xRange;
        int ry = checker.yRange;
        int rz = checker.zRange;
        if (rx < 0 || ry < 0 || rz < 0) {
            return false;
        }

        boolean exactClass = checker.getClass() == RitualChecker.class;
        Predicate<BlockEntity> bePredicate = GoetyCommonCompat.getRitualBlockEntityPredicate(checker);
        if (exactClass && bePredicate == null) {
            return false;
        }

        boolean cacheable = exactClass && isStatelessPredicate(bePredicate);
        long now = level.m_46467_();
        CacheKey key = null;
        if (cacheable) {
            key = new CacheKey(origin.m_121878_(), bePredicate.getClass(), rx, ry, rz, totalCount, true);
            ConcurrentHashMap<CacheKey, CacheEntry> map = getLevelMap(level, false);
            if (map != null) {
                CacheEntry entry = map.get(key);
                if (entry != null) {
                    long age = now - entry.gameTime;
                    if (age >= 0L && age < TTL_TICKS) {
                        return entry.valid;
                    }
                }
            }
        }

        boolean valid;
        if (exactClass && !predicateAcceptsNull(bePredicate)) {
            valid = GoetyChunkBlockEntityLookup.countMatchingBlockEntities(
                    level, origin, rx, ry, rz, bePredicate, totalCount) >= totalCount;
        } else {
            valid = scanBlockEntitiesMutable(checker, exactClass, bePredicate, level, origin, rx, ry, rz, totalCount);
        }

        if (cacheable) {
            ConcurrentHashMap<CacheKey, CacheEntry> map = getLevelMap(level, true);
            if (map.size() >= MAX_ENTRIES_PER_LEVEL) {
                map.clear();
            }
            map.put(key, new CacheEntry(now, valid));
        }
        return valid;
    }

    private static boolean scanStandardBlocks(
            Level level,
            BlockPos origin,
            int rx,
            int ry,
            int rz,
            int totalCount,
            Predicate<BlockState> predicate
    ) {
        int ox = origin.m_123341_();
        int oy = origin.m_123342_();
        int oz = origin.m_123343_();
        int minX = ox - rx;
        int maxX = ox + rx;
        int minY = oy - ry;
        int maxY = oy + ry;
        int minZ = oz - rz;
        int maxZ = oz + rz;

        ChunkSource chunkSource = level.m_7726_();
        BlockPos.MutableBlockPos mutablePos = new BlockPos.MutableBlockPos();
        int count = 0;

        int minCx = minX >> 4;
        int maxCx = maxX >> 4;
        int minCz = minZ >> 4;
        int maxCz = maxZ >> 4;

        for (int cx = minCx; cx <= maxCx; cx++) {
            int startX = Math.max(minX, cx << 4);
            int endX = Math.min(maxX, (cx << 4) + 15);
            for (int cz = minCz; cz <= maxCz; cz++) {
                int startZ = Math.max(minZ, cz << 4);
                int endZ = Math.min(maxZ, (cz << 4) + 15);
                LevelChunk chunk = chunkSource.m_7131_(cx, cz);
                if (chunk == null) {
                    if (predicate.test(Blocks.f_50626_.m_49966_())) {
                        int volume = (endX - startX + 1) * (endZ - startZ + 1) * (maxY - minY + 1);
                        count += volume;
                        if (count >= totalCount) {
                            return true;
                        }
                    }
                    continue;
                }
                for (int x = startX; x <= endX; x++) {
                    for (int z = startZ; z <= endZ; z++) {
                        for (int y = minY; y <= maxY; y++) {
                            mutablePos.m_122178_(x, y, z);
                            BlockState state = chunk.m_8055_(mutablePos);
                            if (predicate.test(state)) {
                                count++;
                                if (count >= totalCount) {
                                    return true;
                                }
                            }
                        }
                    }
                }
            }
        }
        return false;
    }

    private static boolean scanCustomCheckerBlocks(
            RitualChecker checker,
            Level level,
            BlockPos origin,
            int rx,
            int ry,
            int rz,
            int totalCount
    ) {
        int ox = origin.m_123341_();
        int oy = origin.m_123342_();
        int oz = origin.m_123343_();
        ChunkSource chunkSource = level.m_7726_();
        BlockPos.MutableBlockPos mutablePos = new BlockPos.MutableBlockPos();
        int count = 0;

        int lastCx = Integer.MIN_VALUE;
        int lastCz = Integer.MIN_VALUE;
        LevelChunk lastChunk = null;

        for (int dx = -rx; dx <= rx; dx++) {
            int x = ox + dx;
            int cx = x >> 4;
            for (int dy = -ry; dy <= ry; dy++) {
                int y = oy + dy;
                for (int dz = -rz; dz <= rz; dz++) {
                    int z = oz + dz;
                    int cz = z >> 4;
                    if (cx != lastCx || cz != lastCz) {
                        lastCx = cx;
                        lastCz = cz;
                        lastChunk = chunkSource.m_7131_(cx, cz);
                    }
                    mutablePos.m_122178_(x, y, z);
                    BlockState state = lastChunk != null ? lastChunk.m_8055_(mutablePos) : Blocks.f_50626_.m_49966_();
                    if (checker.isCorrectBlock(state, mutablePos)) {
                        count++;
                        if (count >= totalCount) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    private static boolean scanBlockEntitiesMutable(
            RitualChecker checker,
            boolean exactClass,
            Predicate<BlockEntity> bePredicate,
            Level level,
            BlockPos origin,
            int rx,
            int ry,
            int rz,
            int totalCount
    ) {
        int ox = origin.m_123341_();
        int oy = origin.m_123342_();
        int oz = origin.m_123343_();
        ChunkSource chunkSource = level.m_7726_();
        BlockPos.MutableBlockPos mutablePos = new BlockPos.MutableBlockPos();
        int count = 0;

        int lastCx = Integer.MIN_VALUE;
        int lastCz = Integer.MIN_VALUE;
        LevelChunk lastChunk = null;

        for (int dx = -rx; dx <= rx; dx++) {
            int x = ox + dx;
            int cx = x >> 4;
            for (int dy = -ry; dy <= ry; dy++) {
                int y = oy + dy;
                for (int dz = -rz; dz <= rz; dz++) {
                    int z = oz + dz;
                    int cz = z >> 4;
                    if (cx != lastCx || cz != lastCz) {
                        lastCx = cx;
                        lastCz = cz;
                        lastChunk = chunkSource.m_7131_(cx, cz);
                    }
                    mutablePos.m_122178_(x, y, z);
                    BlockEntity be = lastChunk != null ? lastChunk.m_7702_(mutablePos) : null;
                    boolean matched = exactClass
                            ? bePredicate.test(be)
                            : GoetyCommonCompat.invokeIsCorrectBlockEntity(checker, be, mutablePos);
                    if (matched) {
                        count++;
                        if (count >= totalCount) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    private static boolean predicateAcceptsNull(Predicate<BlockEntity> predicate) {
        try {
            return predicate.test(null);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isStatelessPredicate(Predicate<?> predicate) {
        if (predicate == null) {
            return false;
        }
        return STATELESS_PREDICATES.computeIfAbsent(
                predicate.getClass(),
                cls -> cls.getDeclaredFields().length == 0
        );
    }

    private static ConcurrentHashMap<CacheKey, CacheEntry> getLevelMap(Level level, boolean create) {
        synchronized (LEVEL_CACHE) {
            ConcurrentHashMap<CacheKey, CacheEntry> map = LEVEL_CACHE.get(level);
            if (map == null && create) {
                map = new ConcurrentHashMap<>();
                LEVEL_CACHE.put(level, map);
            }
            return map;
        }
    }

    private record CacheKey(
            long posLong,
            Object discriminator,
            int rx,
            int ry,
            int rz,
            int totalCount,
            boolean entityFlag
    ) {
    }

    private record CacheEntry(long gameTime, boolean valid) {
    }
}
