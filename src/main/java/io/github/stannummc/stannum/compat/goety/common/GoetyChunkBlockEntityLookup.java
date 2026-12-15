package io.github.stannummc.stannum.compat.goety.common;

import com.Polarice3.Goety.common.blocks.entities.DarkAltarBlockEntity;
import com.Polarice3.Goety.common.blocks.entities.PedestalBlockEntity;
import com.Polarice3.Goety.common.blocks.entities.VoidShrineBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.chunk.ChunkSource;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Non-chunk-loading BlockEntity spatial lookup across loaded {@link LevelChunk}s.
 * Replaces 17^3 (4,913) {@code BlockPos} cubic scans in Goety rituals, cauldrons, braziers, and {@code BlockFinder}.
 */
public final class GoetyChunkBlockEntityLookup {

    private GoetyChunkBlockEntityLookup() {
    }

    public static BlockEntity findFirstByType(
            BlockEntityType<?> targetType,
            Level level,
            BlockPos origin,
            int rx,
            int ry,
            int rz
    ) {
        if (targetType == null || level == null || origin == null || rx < 0 || ry < 0 || rz < 0) {
            return null;
        }
        int ox = origin.m_123341_();
        int oy = origin.m_123342_();
        int oz = origin.m_123343_();
        int minX = ox - rx;
        int maxX = ox + rx;
        int minY = oy - ry;
        int maxY = oy + ry;
        int minZ = oz - rz;
        int maxZ = oz + rz;

        int minCx = minX >> 4;
        int maxCx = maxX >> 4;
        int minCz = minZ >> 4;
        int maxCz = maxZ >> 4;

        ChunkSource chunkSource = level.m_7726_();
        BlockEntity best = null;
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                LevelChunk chunk = chunkSource.m_7131_(cx, cz);
                if (chunk == null) {
                    continue;
                }
                Map<BlockPos, BlockEntity> map = chunk.m_62954_();
                if (map.isEmpty()) {
                    continue;
                }
                for (BlockEntity be : map.values()) {
                    if (be == null || be.m_58901_() || be.m_58903_() != targetType) {
                        continue;
                    }
                    BlockPos pos = be.m_58899_();
                    int px = pos.m_123341_();
                    if (px < minX || px > maxX) {
                        continue;
                    }
                    int py = pos.m_123342_();
                    if (py < minY || py > maxY) {
                        continue;
                    }
                    int pz = pos.m_123343_();
                    if (pz < minZ || pz > maxZ) {
                        continue;
                    }
                    if (best == null || compareCubeOrder(pos, best.m_58899_()) < 0) {
                        best = be;
                    }
                }
            }
        }
        return best;
    }

    public static List<PedestalBlockEntity> collectPedestals(Level level, BlockPos origin, int range) {
        List<PedestalBlockEntity> result = new ArrayList<>();
        if (level == null || origin == null || range < 0) {
            return result;
        }
        int ox = origin.m_123341_();
        int oy = origin.m_123342_();
        int oz = origin.m_123343_();
        int minX = ox - range;
        int maxX = ox + range;
        int minY = oy - range;
        int maxY = oy + range;
        int minZ = oz - range;
        int maxZ = oz + range;

        int minCx = minX >> 4;
        int maxCx = maxX >> 4;
        int minCz = minZ >> 4;
        int maxCz = maxZ >> 4;

        ChunkSource chunkSource = level.m_7726_();
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                LevelChunk chunk = chunkSource.m_7131_(cx, cz);
                if (chunk == null) {
                    continue;
                }
                Map<BlockPos, BlockEntity> map = chunk.m_62954_();
                if (map.isEmpty()) {
                    continue;
                }
                for (BlockEntity be : map.values()) {
                    if (!(be instanceof PedestalBlockEntity pedestal) || be.m_58901_()) {
                        continue;
                    }
                    if (be instanceof DarkAltarBlockEntity || be instanceof VoidShrineBlockEntity) {
                        continue;
                    }
                    BlockPos pos = be.m_58899_();
                    int px = pos.m_123341_();
                    if (px < minX || px > maxX) {
                        continue;
                    }
                    int py = pos.m_123342_();
                    if (py < minY || py > maxY) {
                        continue;
                    }
                    int pz = pos.m_123343_();
                    if (pz < minZ || pz > maxZ) {
                        continue;
                    }
                    result.add(pedestal);
                }
            }
        }
        return result;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void collectSoulCandles(Level level, BlockPos origin, int range, List outList) {
        if (outList == null) {
            return;
        }
        outList.clear();
        if (level == null || origin == null || range < 0) {
            return;
        }
        int ox = origin.m_123341_();
        int oy = origin.m_123342_();
        int oz = origin.m_123343_();
        int minX = ox - range;
        int maxX = ox + range;
        int minY = oy - range;
        int maxY = oy + range;
        int minZ = oz - range;
        int maxZ = oz + range;

        int minCx = minX >> 4;
        int maxCx = maxX >> 4;
        int minCz = minZ >> 4;
        int maxCz = maxZ >> 4;

        ChunkSource chunkSource = level.m_7726_();
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                LevelChunk chunk = chunkSource.m_7131_(cx, cz);
                if (chunk == null) {
                    continue;
                }
                Map<BlockPos, BlockEntity> map = chunk.m_62954_();
                if (map.isEmpty()) {
                    continue;
                }
                for (BlockEntity be : map.values()) {
                    if (be == null || be.m_58901_()) {
                        continue;
                    }
                    BlockPos pos = be.m_58899_();
                    int px = pos.m_123341_();
                    if (px < minX || px > maxX) {
                        continue;
                    }
                    int py = pos.m_123342_();
                    if (py < minY || py > maxY) {
                        continue;
                    }
                    int pz = pos.m_123343_();
                    if (pz < minZ || pz > maxZ) {
                        continue;
                    }
                    if (GoetyCommonCompat.hasSoulCandleSouls(be)) {
                        outList.add(be);
                    }
                }
            }
        }
    }

    public static int countMatchingBlockEntities(
            Level level,
            BlockPos origin,
            int rx,
            int ry,
            int rz,
            Predicate<BlockEntity> predicate,
            int targetCount
    ) {
        if (targetCount <= 0) {
            return 0;
        }
        if (level == null || origin == null || predicate == null || rx < 0 || ry < 0 || rz < 0) {
            return 0;
        }
        int ox = origin.m_123341_();
        int oy = origin.m_123342_();
        int oz = origin.m_123343_();
        int minX = ox - rx;
        int maxX = ox + rx;
        int minY = oy - ry;
        int maxY = oy + ry;
        int minZ = oz - rz;
        int maxZ = oz + rz;

        int minCx = minX >> 4;
        int maxCx = maxX >> 4;
        int minCz = minZ >> 4;
        int maxCz = maxZ >> 4;

        ChunkSource chunkSource = level.m_7726_();
        int count = 0;
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                LevelChunk chunk = chunkSource.m_7131_(cx, cz);
                if (chunk == null) {
                    continue;
                }
                Map<BlockPos, BlockEntity> map = chunk.m_62954_();
                if (map.isEmpty()) {
                    continue;
                }
                for (BlockEntity be : map.values()) {
                    if (be == null || be.m_58901_()) {
                        continue;
                    }
                    BlockPos pos = be.m_58899_();
                    int px = pos.m_123341_();
                    if (px < minX || px > maxX) {
                        continue;
                    }
                    int py = pos.m_123342_();
                    if (py < minY || py > maxY) {
                        continue;
                    }
                    int pz = pos.m_123343_();
                    if (pz < minZ || pz > maxZ) {
                        continue;
                    }
                    if (predicate.test(be)) {
                        count++;
                        if (count >= targetCount) {
                            return count;
                        }
                    }
                }
            }
        }
        return count;
    }

    private static int compareCubeOrder(BlockPos a, BlockPos b) {
        int cmp = Integer.compare(a.m_123341_(), b.m_123341_());
        if (cmp != 0) {
            return cmp;
        }
        cmp = Integer.compare(a.m_123342_(), b.m_123342_());
        if (cmp != 0) {
            return cmp;
        }
        return Integer.compare(a.m_123343_(), b.m_123343_());
    }
}
