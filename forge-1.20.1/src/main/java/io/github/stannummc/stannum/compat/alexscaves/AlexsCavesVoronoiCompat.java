package io.github.stannummc.stannum.compat.alexscaves;

import com.github.alexmodguy.alexscaves.server.misc.VoronoiGenerator;
import net.minecraft.world.level.levelgen.synth.PerlinSimplexNoise;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;

/**
 * Zero-varargs, zero-intermediate-{@link Vec3} Voronoi math and thread-safe 256-slot 2D column cache
 * for {@code Alex's Caves} {@code VoronoiGenerator} and {@code ACBiomeRarity}.
 */
public final class AlexsCavesVoronoiCompat {
    private static final int PRIME_X = 501125321;
    private static final int PRIME_Y = 1136930381;
    private static final int PRIME_Z = 1720413743;
    private static final int HASH_MULTIPLIER = 668265261;

    private static final double INITIAL_DISTANCE = 3.4028234663852886E38D;
    private static final double JITTER_2D = 0.43701595067977905D;
    private static final double JITTER_3D = 0.39614352583885193D;
    private static final double HASH_SCALE = 4.6566128730773926E-10D;

    private static final int CACHE_SIZE = 256;
    private static final int CACHE_MASK = CACHE_SIZE - 1;
    private static final ThreadLocal<QuadCache> QUAD_CACHE = ThreadLocal.withInitial(QuadCache::new);

    private AlexsCavesVoronoiCompat() {}

    public interface GeneratorAccess {
        double stannum$offsetAmount();

        VoronoiGenerator.DistanceType stannum$distanceType();

        double[] stannum$randVecs2D();
    }

    public static VoronoiGenerator.VoronoiInfo get2(
            long seed,
            double offsetAmount,
            VoronoiGenerator.DistanceType distanceType,
            double[] randVecs2D,
            double x,
            double z
    ) {
        int cellX = (int) Math.round(x);
        int cellZ = (int) Math.round(z);
        double dist0 = INITIAL_DISTANCE;
        double dist1 = INITIAL_DISTANCE;
        int closestHash = 0;
        double jitter = JITTER_2D * offsetAmount;
        int primedX = (cellX - 1) * PRIME_X;
        int primedZBase = (cellZ - 1) * PRIME_Z;
        double localX = (double) cellX;
        double localZ = (double) cellZ;
        double cellPosX = (double) cellX;
        double cellPosZ = (double) cellZ;
        int intSeed = (int) seed;

        for (int xi = cellX - 1; xi <= cellX + 1; xi++) {
            int primedZ = primedZBase;
            for (int zi = cellZ - 1; zi <= cellZ + 1; zi++) {
                int hash = (intSeed ^ primedX ^ primedZ) * HASH_MULTIPLIER;
                int idx = hash & 510;
                double ox = randVecs2D[idx] * jitter;
                double oz = randVecs2D[idx | 1] * jitter;
                double vx = (double) xi - x + ox;
                double vz = (double) zi - z + oz;
                double d = distanceType.getComparisonLength(vx, 0.0D, vz);
                if (d < dist0) {
                    dist1 = dist0;
                    dist0 = d;
                    closestHash = hash;
                    localX = vx;
                    localZ = vz;
                    cellPosX = (double) xi + ox;
                    cellPosZ = (double) zi + oz;
                }
                primedZ += PRIME_Z;
            }
            primedX += PRIME_X;
        }

        return new VoronoiGenerator.VoronoiInfo(
                distanceType.getDistance(dist0),
                distanceType.getDistance(dist1),
                (double) closestHash * HASH_SCALE,
                new Vec3(cellPosX, 0.0D, cellPosZ),
                new Vec3(localX, 0.0D, localZ)
        );
    }

    public static VoronoiGenerator.VoronoiInfo get2Filtered(
            long seed,
            double offsetAmount,
            VoronoiGenerator.DistanceType distanceType,
            double[] randVecs2D,
            double x,
            double z,
            double maxDistanceExclusive
    ) {
        int cellX = (int) Math.round(x);
        int cellZ = (int) Math.round(z);
        double dist0 = INITIAL_DISTANCE;
        double dist1 = INITIAL_DISTANCE;
        int closestHash = 0;
        double jitter = JITTER_2D * offsetAmount;
        int primedX = (cellX - 1) * PRIME_X;
        int primedZBase = (cellZ - 1) * PRIME_Z;
        double localX = (double) cellX;
        double localZ = (double) cellZ;
        double cellPosX = (double) cellX;
        double cellPosZ = (double) cellZ;
        int intSeed = (int) seed;

        for (int xi = cellX - 1; xi <= cellX + 1; xi++) {
            int primedZ = primedZBase;
            for (int zi = cellZ - 1; zi <= cellZ + 1; zi++) {
                int hash = (intSeed ^ primedX ^ primedZ) * HASH_MULTIPLIER;
                int idx = hash & 510;
                double ox = randVecs2D[idx] * jitter;
                double oz = randVecs2D[idx | 1] * jitter;
                double vx = (double) xi - x + ox;
                double vz = (double) zi - z + oz;
                double d = distanceType.getComparisonLength(vx, 0.0D, vz);
                if (d < dist0) {
                    dist1 = dist0;
                    dist0 = d;
                    closestHash = hash;
                    localX = vx;
                    localZ = vz;
                    cellPosX = (double) xi + ox;
                    cellPosZ = (double) zi + oz;
                }
                primedZ += PRIME_Z;
            }
            primedX += PRIME_X;
        }

        double finalDist0 = distanceType.getDistance(dist0);
        if (!(finalDist0 < maxDistanceExclusive)) {
            return null;
        }
        return new VoronoiGenerator.VoronoiInfo(
                finalDist0,
                distanceType.getDistance(dist1),
                (double) closestHash * HASH_SCALE,
                new Vec3(cellPosX, 0.0D, cellPosZ),
                new Vec3(localX, 0.0D, localZ)
        );
    }

    public static VoronoiGenerator.VoronoiInfo get3(
            long seed,
            double offsetAmount,
            VoronoiGenerator.DistanceType distanceType,
            double[] randVecs3D,
            double x,
            double y,
            double z
    ) {
        int cellX = (int) Math.round(x);
        int cellY = (int) Math.round(y);
        int cellZ = (int) Math.round(z);
        double dist0 = INITIAL_DISTANCE;
        double dist1 = INITIAL_DISTANCE;
        int closestHash = 0;
        double jitter = JITTER_3D * offsetAmount;
        int primedX = (cellX - 1) * PRIME_X;
        int primedYBase = (cellY - 1) * PRIME_Y;
        int primedZBase = (cellZ - 1) * PRIME_Z;
        double localX = (double) cellX;
        double localY = (double) cellY;
        double localZ = (double) cellZ;
        double cellPosX = (double) cellX;
        double cellPosY = (double) cellY;
        double cellPosZ = (double) cellZ;
        int intSeed = (int) seed;

        for (int xi = cellX - 1; xi <= cellX + 1; xi++) {
            int primedY = primedYBase;
            for (int yi = cellY - 1; yi <= cellY + 1; yi++) {
                int primedZ = primedZBase;
                for (int zi = cellZ - 1; zi <= cellZ + 1; zi++) {
                    int hash = (intSeed ^ primedX ^ primedY ^ primedZ) * HASH_MULTIPLIER;
                    int idx = hash & 1020;
                    double ox = randVecs3D[idx] * jitter;
                    double oy = randVecs3D[idx | 1] * jitter;
                    double oz = randVecs3D[idx | 2] * jitter;
                    double vx = (double) xi - x + ox;
                    double vy = (double) yi - y + oy;
                    double vz = (double) zi - z + oz;
                    double d = distanceType.getComparisonLength(vx, vy, vz);
                    dist1 = Math.min(Math.max(dist1, d), dist0);
                    if (d < dist0) {
                        dist0 = d;
                        closestHash = hash;
                        localX = vx;
                        localY = vy;
                        localZ = vz;
                        cellPosX = (double) xi + ox;
                        cellPosY = (double) yi + oy;
                        cellPosZ = (double) zi + oz;
                    }
                    primedZ += PRIME_Z;
                }
                primedY += PRIME_Y;
            }
            primedX += PRIME_X;
        }

        return new VoronoiGenerator.VoronoiInfo(
                distanceType.getDistance(dist0),
                distanceType.getDistance(dist1),
                (double) closestHash * HASH_SCALE,
                new Vec3(cellPosX, cellPosY, cellPosZ),
                new Vec3(localX, localY, localZ)
        );
    }

    public static VoronoiGenerator.VoronoiInfo getRareBiomeInfoCached(
            long seed,
            int x,
            int z,
            double separationDistance,
            double biomeSize,
            double widthRandomness,
            PerlinSimplexNoise noiseX,
            PerlinSimplexNoise noiseZ,
            VoronoiGenerator generator
    ) {
        if (!(generator instanceof GeneratorAccess access)) {
            return null;
        }
        double offsetAmount = access.stannum$offsetAmount();
        VoronoiGenerator.DistanceType distanceType = access.stannum$distanceType();
        double[] randVecs2D = access.stannum$randVecs2D();
        if (distanceType == null || randVecs2D == null || randVecs2D.length < 512) {
            return null;
        }

        QuadCache cache = QUAD_CACHE.get();
        cache.syncConfig(separationDistance, biomeSize, offsetAmount, widthRandomness, distanceType.ordinal());

        int h = (int) (seed ^ (seed >>> 32));
        h ^= x * 0x9E3779B9;
        h ^= z * 0x85EBCA6B;
        h ^= (h >>> 16);
        int slot0 = h & CACHE_MASK;
        int epoch = cache.epoch;

        if (cache.slotEpochs[slot0] == epoch
                && cache.seeds[slot0] == seed
                && cache.xs[slot0] == x
                && cache.zs[slot0] == z) {
            return cache.values[slot0];
        }

        int slot1 = (slot0 + 1) & CACHE_MASK;
        if (cache.slotEpochs[slot1] == epoch
                && cache.seeds[slot1] == seed
                && cache.xs[slot1] == x
                && cache.zs[slot1] == z) {
            VoronoiGenerator.VoronoiInfo hit = cache.values[slot1];
            // Promote hit to primary probe slot while keeping displaced entry in victim slot.
            cache.slotEpochs[slot1] = cache.slotEpochs[slot0];
            cache.seeds[slot1] = cache.seeds[slot0];
            cache.xs[slot1] = cache.xs[slot0];
            cache.zs[slot1] = cache.zs[slot0];
            cache.values[slot1] = cache.values[slot0];

            cache.slotEpochs[slot0] = epoch;
            cache.seeds[slot0] = seed;
            cache.xs[slot0] = x;
            cache.zs[slot0] = z;
            cache.values[slot0] = hit;
            return hit;
        }

        double sampleX = (double) x / separationDistance;
        double sampleZ = (double) z / separationDistance;
        double offX = widthRandomness * noiseX.m_75449_(sampleX, sampleZ, false);
        double offZ = widthRandomness * noiseZ.m_75449_(sampleX, sampleZ, false);
        VoronoiGenerator.VoronoiInfo computed = get2Filtered(
                seed,
                offsetAmount,
                distanceType,
                randVecs2D,
                sampleX + offX,
                sampleZ + offZ,
                biomeSize / separationDistance
        );

        if (cache.slotEpochs[slot0] == epoch) {
            cache.slotEpochs[slot1] = epoch;
            cache.seeds[slot1] = cache.seeds[slot0];
            cache.xs[slot1] = cache.xs[slot0];
            cache.zs[slot1] = cache.zs[slot0];
            cache.values[slot1] = cache.values[slot0];
        }
        cache.slotEpochs[slot0] = epoch;
        cache.seeds[slot0] = seed;
        cache.xs[slot0] = x;
        cache.zs[slot0] = z;
        cache.values[slot0] = computed;
        return computed;
    }

    private static final class QuadCache {
        private int epoch = 1;
        private boolean configInitialized;
        private long sepBits;
        private long sizeBits;
        private long offsetBits;
        private long widthRandBits;
        private int distTypeOrdinal;

        private final int[] slotEpochs = new int[CACHE_SIZE];
        private final long[] seeds = new long[CACHE_SIZE];
        private final int[] xs = new int[CACHE_SIZE];
        private final int[] zs = new int[CACHE_SIZE];
        private final VoronoiGenerator.VoronoiInfo[] values = new VoronoiGenerator.VoronoiInfo[CACHE_SIZE];

        private void syncConfig(double sep, double size, double offset, double widthRand, int distOrdinal) {
            long sb = Double.doubleToRawLongBits(sep);
            long zb = Double.doubleToRawLongBits(size);
            long ob = Double.doubleToRawLongBits(offset);
            long wb = Double.doubleToRawLongBits(widthRand);
            if (!configInitialized
                    || sb != sepBits
                    || zb != sizeBits
                    || ob != offsetBits
                    || wb != widthRandBits
                    || distOrdinal != distTypeOrdinal) {
                configInitialized = true;
                sepBits = sb;
                sizeBits = zb;
                offsetBits = ob;
                widthRandBits = wb;
                distTypeOrdinal = distOrdinal;
                Arrays.fill(values, null);
                int nextEpoch = epoch + 1;
                if (nextEpoch <= 0) {
                    Arrays.fill(slotEpochs, 0);
                    nextEpoch = 1;
                }
                epoch = nextEpoch;
            }
        }
    }
}
