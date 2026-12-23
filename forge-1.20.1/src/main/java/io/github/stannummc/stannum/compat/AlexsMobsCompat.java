package io.github.stannummc.stannum.compat;

import com.github.alexthe666.alexsmobs.entity.EntityCrow;
import com.github.alexthe666.alexsmobs.entity.ai.CrowAICircleCrops;
import com.github.alexthe666.alexsmobs.misc.AMTagRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.MoveToBlockGoal;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkSource;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.function.Predicate;

/**
 * Chunk-section palette-prechecked block search and vertical column scan helpers
 * for Alex's Mobs {@link EntityCrow} ({@code CrowAICircleCrops}, {@code AIAvoidPumpkins},
 * {@code getCrowGround}, and {@code isOverWater}).
 */
public final class AlexsMobsCompat {
    public static final boolean FAST_CROW_AI_ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.alexsMobsFastCrowAi", "true"));

    private static final Predicate<BlockState> CROW_FOOD_PREDICATE =
            state -> state.m_204336_(AMTagRegistry.CROW_FOODBLOCKS);

    private static final Predicate<BlockState> CROW_FEAR_PREDICATE =
            state -> state.m_204336_(AMTagRegistry.CROW_FEARS);

    private static final MethodHandle MOVE_GOAL_SEARCH_RANGE_MH;
    private static final MethodHandle MOVE_GOAL_VERTICAL_RANGE_MH;
    private static final boolean MOVE_GOAL_HANDLES_READY;

    private static final ThreadLocal<SectionGridCache> SECTION_GRID_CACHE =
            ThreadLocal.withInitial(SectionGridCache::new);

    static {
        MethodHandle searchMh = null;
        MethodHandle verticalMh = null;
        try {
            Field sf = findField(MoveToBlockGoal.class, new String[]{"f_25606_", "searchRange"});
            Field vf = findField(MoveToBlockGoal.class, new String[]{"f_25607_", "verticalSearchRange"});
            if (sf != null && vf != null) {
                sf.setAccessible(true);
                vf.setAccessible(true);
                searchMh = MethodHandles.lookup().unreflectGetter(sf);
                verticalMh = MethodHandles.lookup().unreflectGetter(vf);
            }
        } catch (Throwable ignored) {
        }
        MOVE_GOAL_SEARCH_RANGE_MH = searchMh;
        MOVE_GOAL_VERTICAL_RANGE_MH = verticalMh;
        MOVE_GOAL_HANDLES_READY = searchMh != null && verticalMh != null;
    }

    private AlexsMobsCompat() {
    }

    public static boolean areMoveGoalHandlesReady() {
        return MOVE_GOAL_HANDLES_READY;
    }

    private static Field findField(Class<?> owner, String[] names) {
        for (String name : names) {
            try {
                return owner.getDeclaredField(name);
            } catch (NoSuchFieldException ignored) {
            }
        }
        return null;
    }

    public static int readMoveGoalSearchRange(MoveToBlockGoal goal) {
        if (!MOVE_GOAL_HANDLES_READY) {
            return -1;
        }
        try {
            return (int) MOVE_GOAL_SEARCH_RANGE_MH.invokeExact(goal);
        } catch (Throwable error) {
            return -1;
        }
    }

    public static int readMoveGoalVerticalRange(MoveToBlockGoal goal) {
        if (!MOVE_GOAL_HANDLES_READY) {
            return -1;
        }
        try {
            return (int) MOVE_GOAL_VERTICAL_RANGE_MH.invokeExact(goal);
        } catch (Throwable error) {
            return -1;
        }
    }

    private static boolean isAirTagged(TagKey<Block> tag) {
        return Blocks.f_50016_.m_49966_().m_204336_(tag)
                || Blocks.f_50626_.m_49966_().m_204336_(tag);
    }

    /**
     * Abstraction for deterministic offline fuzz testing of section-palette prechecking
     * and exact {@code MoveToBlockGoal} / {@code AIAvoidPumpkins} spiral coordinate order.
     */
    public interface SectionBlockAccess {
        int minBuildHeight();

        int maxBuildHeightExclusive();

        /**
         * Non-loading check: returns {@code -1} if chunk is unloaded (must fall back to lazy loading),
         * {@code 0} if loaded and section definitely has zero matching blocks, or {@code 1} if section may match.
         */
        int probeLoadedSection(int cx, int sy, int cz);

        /**
         * Lazily loads chunk {@code (cx, cz)} if needed and returns {@code true} if section {@code sy} may match.
         */
        boolean loadAndCheckSectionMayMatch(int cx, int sy, int cz);

        /**
         * Tests exact block at {@code (x, y, z)} within a section that returned {@code true} from
         * {@link #loadAndCheckSectionMayMatch(int, int, int)}.
         */
        boolean matchesBlockInCandidateSection(int x, int y, int z);

        default boolean passesMobRestriction(int x, int y, int z) {
            return true;
        }
    }

    /**
     * Exact {@code MoveToBlockGoal.findNearestBlock} ({@code m_25626_}) spiral search with
     * section-level palette precheck + lazy per-section {@code maybeHas} memoization.
     */
    public static BlockPos searchMoveToBlockSpiral(
            int ox, int oy, int oz,
            int horizontalRange, int verticalStart, int verticalRange,
            SectionBlockAccess access) {
        if (horizontalRange <= 0 || verticalStart > verticalRange) {
            return null;
        }
        int radius = horizontalRange - 1;
        // Compute exact Y min/max visited by k loop: k = verticalStart; k <= verticalRange; k = k > 0 ? -k : 1 - k
        int minY = Integer.MAX_VALUE;
        int maxY = Integer.MIN_VALUE;
        for (int k = verticalStart; k <= verticalRange; k = k > 0 ? -k : 1 - k) {
            int y = oy + k - 1;
            if (y < minY) minY = y;
            if (y > maxY) maxY = y;
        }
        int clampedMinY = Math.max(access.minBuildHeight(), minY);
        int clampedMaxY = Math.min(access.maxBuildHeightExclusive() - 1, maxY);
        if (clampedMinY > clampedMaxY) {
            return null;
        }

        int minCx = (ox - radius) >> 4;
        int maxCx = (ox + radius) >> 4;
        int minCz = (oz - radius) >> 4;
        int maxCz = (oz + radius) >> 4;
        int minSy = clampedMinY >> 4;
        int maxSy = clampedMaxY >> 4;

        if (!anySectionMayContainTarget(minCx, maxCx, minSy, maxSy, minCz, maxCz, access)) {
            return null;
        }

        SectionGridCache grid = SECTION_GRID_CACHE.get();
        boolean acquired = grid.tryAcquire(minCx, maxCx, minSy, maxSy, minCz, maxCz);
        try {
            for (int k = verticalStart; k <= verticalRange; k = k > 0 ? -k : 1 - k) {
                int py = oy + k - 1;
                if (py < clampedMinY || py > clampedMaxY) {
                    continue;
                }
                int sy = py >> 4;
                for (int r = 0; r < horizontalRange; ++r) {
                    for (int dx = 0; dx <= r; dx = dx > 0 ? -dx : 1 - dx) {
                        int px = ox + dx;
                        int cx = px >> 4;
                        for (int dz = (dx < r && dx > -r) ? r : 0; dz <= r; dz = dz > 0 ? -dz : 1 - dz) {
                            int pz = oz + dz;
                            if (!access.passesMobRestriction(px, py, pz)) {
                                continue;
                            }
                            int cz = pz >> 4;
                            boolean secMayMatch = acquired
                                    ? grid.sectionMayMatch(cx, sy, cz, access)
                                    : access.loadAndCheckSectionMayMatch(cx, sy, cz);
                            if (secMayMatch && access.matchesBlockInCandidateSection(px, py, pz)) {
                                return new BlockPos(px, py, pz);
                            }
                        }
                    }
                }
            }
            return null;
        } finally {
            if (acquired) {
                grid.release();
            }
        }
    }

    /**
     * Exact {@code EntityCrow$AIAvoidPumpkins.searchForDestination} spiral search ({@code dyLoop = -8..2},
     * {@code yOffset = dyLoop - 1}, {@code r = 0..searchLength - 1}) with section-level palette precheck.
     */
    public static BlockPos searchAvoidPumpkinsSpiral(
            int ox, int oy, int oz, int searchLength, SectionBlockAccess access) {
        if (searchLength <= 0) {
            return null;
        }
        int radius = searchLength - 1;
        int minY = oy - 9; // dyLoop = -8 -> dyLoop - 1 = -9
        int maxY = oy + 1; // dyLoop = +2 -> dyLoop - 1 = +1
        int clampedMinY = Math.max(access.minBuildHeight(), minY);
        int clampedMaxY = Math.min(access.maxBuildHeightExclusive() - 1, maxY);
        if (clampedMinY > clampedMaxY) {
            return null;
        }

        int minCx = (ox - radius) >> 4;
        int maxCx = (ox + radius) >> 4;
        int minCz = (oz - radius) >> 4;
        int maxCz = (oz + radius) >> 4;
        int minSy = clampedMinY >> 4;
        int maxSy = clampedMaxY >> 4;

        if (!anySectionMayContainTarget(minCx, maxCx, minSy, maxSy, minCz, maxCz, access)) {
            return null;
        }

        SectionGridCache grid = SECTION_GRID_CACHE.get();
        boolean acquired = grid.tryAcquire(minCx, maxCx, minSy, maxSy, minCz, maxCz);
        try {
            for (int dyLoop = -8; dyLoop <= 2; ++dyLoop) {
                int py = oy + dyLoop - 1;
                if (py < clampedMinY || py > clampedMaxY) {
                    continue;
                }
                int sy = py >> 4;
                for (int r = 0; r < searchLength; ++r) {
                    for (int dx = 0; dx <= r; dx = dx > 0 ? -dx : 1 - dx) {
                        int px = ox + dx;
                        int cx = px >> 4;
                        for (int dz = (dx < r && dx > -r) ? r : 0; dz <= r; dz = dz > 0 ? -dz : 1 - dz) {
                            int pz = oz + dz;
                            int cz = pz >> 4;
                            boolean secMayMatch = acquired
                                    ? grid.sectionMayMatch(cx, sy, cz, access)
                                    : access.loadAndCheckSectionMayMatch(cx, sy, cz);
                            if (secMayMatch && access.matchesBlockInCandidateSection(px, py, pz)) {
                                return new BlockPos(px, py, pz);
                            }
                        }
                    }
                }
            }
            return null;
        } finally {
            if (acquired) {
                grid.release();
            }
        }
    }

    private static boolean anySectionMayContainTarget(
            int minCx, int maxCx, int minSy, int maxSy, int minCz, int maxCz,
            SectionBlockAccess access) {
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                for (int sy = minSy; sy <= maxSy; sy++) {
                    int probe = access.probeLoadedSection(cx, sy, cz);
                    if (probe != 0) {
                        // Either section may have a matching block (1) or chunk is not yet loaded (-1):
                        // enter the exact spiral loop so chunk load order & block coordinates remain identical.
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * Fast path for {@link CrowAICircleCrops} {@code MoveToBlockGoal.m_25626_()}.
     *
     * @return {@code null} if fast path should fall back to {@code super.m_25626_()} (e.g. reflection unavailable
     *         or air tagged); {@link Boolean#TRUE} / {@link Boolean#FALSE} when search completed authoritatively
     *         (with winning immutable {@link BlockPos} stored in {@code outFound[0]}).
     */
    public static Boolean tryFindNearestCropBlock(CrowAICircleCrops goal, PathfinderMob mob,
                                                  int verticalStart, BlockPos[] outFound) {
        if (mob == null) {
            return null;
        }
        int searchRange = readMoveGoalSearchRange(goal);
        int verticalRange = readMoveGoalVerticalRange(goal);
        if (searchRange < 0 || verticalRange < 0 || isAirTagged(AMTagRegistry.CROW_FOODBLOCKS)) {
            return null;
        }
        Level level = mob.m_9236_();
        if (level == null) {
            return null;
        }
        BlockPos origin = mob.m_20183_();
        boolean hasRestriction = mob.m_21536_();
        BlockPos.MutableBlockPos restrictionCursor = hasRestriction ? new BlockPos.MutableBlockPos() : null;
        LevelTagSectionAccess access = new LevelTagSectionAccess(
                level, AMTagRegistry.CROW_FOODBLOCKS, CROW_FOOD_PREDICATE, mob, restrictionCursor);
        try {
            BlockPos found = searchMoveToBlockSpiral(
                    origin.m_123341_(), origin.m_123342_(), origin.m_123343_(),
                    searchRange, verticalStart, verticalRange, access);
            if (found != null) {
                outFound[0] = found;
                return Boolean.TRUE;
            }
            return Boolean.FALSE;
        } finally {
            access.clear();
        }
    }

    /**
     * Fast path for {@code EntityCrow$AIAvoidPumpkins.searchForDestination()}.
     *
     * @return {@code null} if fast path should fall back to upstream; otherwise {@link Boolean#TRUE}/{@link Boolean#FALSE}.
     */
    public static Boolean tryFindNearestPumpkin(EntityCrow crow, int searchLength, BlockPos[] outFound) {
        if (crow == null || isAirTagged(AMTagRegistry.CROW_FEARS)) {
            return null;
        }
        Level level = crow.m_9236_();
        if (level == null) {
            return null;
        }
        BlockPos origin = crow.m_20183_();
        LevelTagSectionAccess access = new LevelTagSectionAccess(
                level, AMTagRegistry.CROW_FEARS, CROW_FEAR_PREDICATE, null, null);
        try {
            BlockPos found = searchAvoidPumpkinsSpiral(
                    origin.m_123341_(), origin.m_123342_(), origin.m_123343_(),
                    searchLength, access);
            if (found != null) {
                outFound[0] = found;
                return Boolean.TRUE;
            }
            return Boolean.FALSE;
        } finally {
            access.clear();
        }
    }

    /**
     * Zero-intermediate-{@code BlockPos} replacement for {@code EntityCrow.getCrowGround(BlockPos)}
     * with single {@link LevelChunk} lookup and 16-block {@code hasOnlyAir()} section jumps.
     */
    @SuppressWarnings("deprecation")
    public static BlockPos findCrowGround(EntityCrow crow, BlockPos in) {
        int x = in.m_123341_();
        int y = (int) crow.m_20186_();
        int z = in.m_123343_();
        if (y <= -64) {
            return new BlockPos(x, y, z);
        }
        Level level = crow.m_9236_();
        int minBuild = level.m_141937_();
        int maxBuildExcl = level.m_151558_();

        // Above build height: getBlockState returns VOID_AIR (!blocksMotion && fluidState.isEmpty)
        if (y >= maxBuildExcl) {
            y = Math.max(-64, maxBuildExcl - 1);
            if (y <= -64) {
                return new BlockPos(x, y, z);
            }
        }

        LevelChunk chunk = level.m_6325_(x >> 4, z >> 4);
        LevelChunkSection[] sections = chunk.m_7103_();
        int minSec = chunk.m_151560_();
        int lx = x & 15;
        int lz = z & 15;

        while (y > -64) {
            if (y < minBuild) {
                // Below minBuildHeight: VOID_AIR (!blocksMotion && fluidState.isEmpty) all the way to -64
                y = -64;
                break;
            }
            int secIdx = (y >> 4) - minSec;
            if (secIdx < 0 || secIdx >= sections.length) {
                y--;
                continue;
            }
            LevelChunkSection section = sections[secIdx];
            if (section == null || section.m_188008_()) {
                int secBottomY = (secIdx + minSec) << 4;
                y = Math.max(-64, secBottomY - 1);
                continue;
            }
            BlockState state = section.m_62982_(lx, y & 15, lz);
            if (state.m_280296_() || !state.m_60819_().m_76178_()) {
                break;
            }
            y--;
        }
        return new BlockPos(x, y, z);
    }

    /**
     * Zero-{@code BlockPos}-allocation replacement for {@code EntityCrow.isOverWater()}
     * with single {@link LevelChunk} lookup and 16-block {@code hasOnlyAir()} section jumps.
     */
    public static boolean isCrowOverWater(EntityCrow crow) {
        BlockPos start = crow.m_20183_();
        int x = start.m_123341_();
        int y = start.m_123342_();
        int z = start.m_123343_();
        Level level = crow.m_9236_();
        int minBuild = level.m_141937_();
        int maxBuildExcl = level.m_151558_();

        if (y > -64 && y >= maxBuildExcl) {
            y = Math.max(-64, maxBuildExcl - 1);
        }

        LevelChunk chunk = level.m_6325_(x >> 4, z >> 4);
        LevelChunkSection[] sections = chunk.m_7103_();
        int minSec = chunk.m_151560_();
        int lx = x & 15;
        int lz = z & 15;

        while (y > -64) {
            if (y < minBuild) {
                y = -64;
                break;
            }
            int secIdx = (y >> 4) - minSec;
            if (secIdx < 0 || secIdx >= sections.length) {
                y--;
                continue;
            }
            LevelChunkSection section = sections[secIdx];
            if (section == null || section.m_188008_()) {
                int secBottomY = (secIdx + minSec) << 4;
                y = Math.max(-64, secBottomY - 1);
                continue;
            }
            BlockState state = section.m_62982_(lx, y & 15, lz);
            if (!state.m_60795_()) {
                return !state.m_60819_().m_76178_();
            }
            y--;
        }

        if (y < minBuild || y >= maxBuildExcl) {
            return false;
        }
        int secIdx = (y >> 4) - minSec;
        if (secIdx < 0 || secIdx >= sections.length) {
            return false;
        }
        LevelChunkSection section = sections[secIdx];
        if (section == null || section.m_188008_()) {
            return false;
        }
        return !section.m_62982_(lx, y & 15, lz).m_60819_().m_76178_();
    }

    private static final class LevelTagSectionAccess implements SectionBlockAccess {
        private final Level level;
        private final ChunkSource chunkSource;
        private final TagKey<Block> tag;
        private final Predicate<BlockState> predicate;
        private final PathfinderMob restrictedMob;
        private final BlockPos.MutableBlockPos restrictionCursor;
        private final int minBuild;
        private final int maxBuildExcl;
        private final int minSec;

        // Small local cache of resolved chunks during an active spiral pass
        private int lastCx = Integer.MIN_VALUE;
        private int lastCz = Integer.MIN_VALUE;
        private LevelChunk lastChunk;
        private int lastSy = Integer.MIN_VALUE;
        private LevelChunkSection lastSection;

        LevelTagSectionAccess(Level level, TagKey<Block> tag, Predicate<BlockState> predicate,
                              PathfinderMob restrictedMob, BlockPos.MutableBlockPos restrictionCursor) {
            this.level = level;
            this.chunkSource = level.m_7726_();
            this.tag = tag;
            this.predicate = predicate;
            this.restrictedMob = restrictedMob;
            this.restrictionCursor = restrictionCursor;
            this.minBuild = level.m_141937_();
            this.maxBuildExcl = level.m_151558_();
            this.minSec = level.m_151560_();
        }

        @Override
        public int minBuildHeight() {
            return this.minBuild;
        }

        @Override
        public int maxBuildHeightExclusive() {
            return this.maxBuildExcl;
        }

        @Override
        public int probeLoadedSection(int cx, int sy, int cz) {
            LevelChunk chunk;
            if (cx == this.lastCx && cz == this.lastCz && this.lastChunk != null) {
                chunk = this.lastChunk;
            } else {
                chunk = this.chunkSource.m_7131_(cx, cz);
                if (chunk == null) {
                    return -1;
                }
                this.lastCx = cx;
                this.lastCz = cz;
                this.lastChunk = chunk;
                this.lastSection = null;
            }
            LevelChunkSection[] sections = chunk.m_7103_();
            int idx = sy - this.minSec;
            if (idx < 0 || idx >= sections.length) {
                return 0;
            }
            LevelChunkSection sec = sections[idx];
            if (sec == null || sec.m_188008_() || !sec.m_63002_(this.predicate)) {
                return 0;
            }
            return 1;
        }

        @Override
        public boolean loadAndCheckSectionMayMatch(int cx, int sy, int cz) {
            LevelChunk chunk = getOrLoadChunk(cx, cz);
            LevelChunkSection[] sections = chunk.m_7103_();
            int idx = sy - this.minSec;
            if (idx < 0 || idx >= sections.length) {
                return false;
            }
            LevelChunkSection sec = sections[idx];
            if (sec == null || sec.m_188008_() || !sec.m_63002_(this.predicate)) {
                return false;
            }
            this.lastSy = sy;
            this.lastSection = sec;
            return true;
        }

        @Override
        public boolean matchesBlockInCandidateSection(int x, int y, int z) {
            int cx = x >> 4;
            int cz = z >> 4;
            int sy = y >> 4;
            LevelChunkSection sec;
            if (cx == this.lastCx && cz == this.lastCz && sy == this.lastSy && this.lastSection != null) {
                sec = this.lastSection;
            } else {
                LevelChunk chunk = getOrLoadChunk(cx, cz);
                LevelChunkSection[] sections = chunk.m_7103_();
                int idx = sy - this.minSec;
                if (idx < 0 || idx >= sections.length) {
                    return false;
                }
                sec = sections[idx];
                if (sec == null || sec.m_188008_()) {
                    return false;
                }
                this.lastSy = sy;
                this.lastSection = sec;
            }
            return sec.m_62982_(x & 15, y & 15, z & 15).m_204336_(this.tag);
        }

        @Override
        public boolean passesMobRestriction(int x, int y, int z) {
            if (this.restrictionCursor == null) {
                return true;
            }
            this.restrictionCursor.m_122178_(x, y, z);
            return this.restrictedMob.m_21444_(this.restrictionCursor);
        }

        private LevelChunk getOrLoadChunk(int cx, int cz) {
            if (cx == this.lastCx && cz == this.lastCz && this.lastChunk != null) {
                return this.lastChunk;
            }
            LevelChunk chunk = this.level.m_6325_(cx, cz);
            this.lastCx = cx;
            this.lastCz = cz;
            this.lastChunk = chunk;
            this.lastSection = null;
            return chunk;
        }

        void clear() {
            this.lastChunk = null;
            this.lastSection = null;
        }
    }

    /**
     * Generation-stamped per-thread section memoization table (0 = unevaluated, 1 = no match, 2 = may match).
     * Eliminates repeated {@code maybeHas} palette scans across the 4,096 blocks of each visited section.
     */
    private static final class SectionGridCache {
        private int[] stamps = new int[256];
        private byte[] states = new byte[256];
        private int generation = 1;
        private boolean inUse;
        private int minCx;
        private int sizeX;
        private int minSy;
        private int sizeY;
        private int minCz;
        private int sizeZ;

        boolean tryAcquire(int minCx, int maxCx, int minSy, int maxSy, int minCz, int maxCz) {
            if (this.inUse) {
                return false;
            }
            int sx = maxCx - minCx + 1;
            int sy = maxSy - minSy + 1;
            int sz = maxCz - minCz + 1;
            int total = sx * sy * sz;
            if (total <= 0 || total > 4096) {
                return false;
            }
            this.inUse = true;
            this.minCx = minCx;
            this.sizeX = sx;
            this.minSy = minSy;
            this.sizeY = sy;
            this.minCz = minCz;
            this.sizeZ = sz;
            if (this.stamps.length < total) {
                int cap = Math.max(total, this.stamps.length * 2);
                this.stamps = new int[cap];
                this.states = new byte[cap];
                this.generation = 1;
            } else {
                this.generation++;
                if (this.generation == 0) {
                    Arrays.fill(this.stamps, 0);
                    this.generation = 1;
                }
            }
            return true;
        }

        boolean sectionMayMatch(int cx, int sy, int cz, SectionBlockAccess access) {
            int idx = ((cx - this.minCx) * this.sizeY + (sy - this.minSy)) * this.sizeZ + (cz - this.minCz);
            if (this.stamps[idx] == this.generation) {
                return this.states[idx] == 2;
            }
            boolean mayMatch = access.loadAndCheckSectionMayMatch(cx, sy, cz);
            this.stamps[idx] = this.generation;
            this.states[idx] = (byte) (mayMatch ? 2 : 1);
            return mayMatch;
        }

        void release() {
            this.inUse = false;
        }
    }
}
