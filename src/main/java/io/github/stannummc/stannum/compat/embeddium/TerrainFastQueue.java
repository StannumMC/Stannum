package io.github.stannummc.stannum.compat.embeddium;

import me.jellysquid.mods.sodium.client.render.chunk.RenderSection;

/** Direct queue access for one traversal wave. */
public interface TerrainFastQueue {
    String WITH_INCOMING_PROPERTY = "stannum.fastTerrainWithIncoming";
    String NO_INCOMING_PROPERTY = "stannum.fastTerrainNoIncoming";

    Object[] stannum$elements();

    int stannum$readIndex();

    void stannum$setReadIndex(int index);

    int stannum$writeIndex();

    void stannum$setWriteIndex(int index);

    Object[] stannum$growAndGetElements(int minimumSize);

    /**
     * Branchless register-friendly equivalent of
     * {@code OcclusionCuller.getOutwardDirections(SectionPos, RenderSection)} taking pre-hoisted
     * camera section coordinates (eliminates 6 unpredictable 50/50 branches per section).
     */
    static int outwardDirections(int originX, int originY, int originZ, RenderSection section) {
        int rx = section.getChunkX() - originX;
        int ry = section.getChunkY() - originY;
        int rz = section.getChunkZ() - originZ;
        return (((~(-rx) >> 31) & 16) | ((~rx >> 31) & 32)
                | ((~(-ry) >> 31) & 1) | ((~ry >> 31) & 2)
                | ((~(-rz) >> 31) & 4) | ((~rz >> 31) & 8));
    }

    /**
     * Computes the conservative inscribed-cube half-width (in chunks) within which any section is
     * mathematically guaranteed to satisfy Embeddium's default cylinder distance filter
     * ({@code dx^2 + dz^2 < searchDistance^2 && |dy| < searchDistance}). Returns {@code -1} when
     * {@code searchDistance} is small or non-finite so callers fall back to exact distance checks.
     */
    static int computeSafeBoxChunks(float searchDistance) {
        if (!(searchDistance >= 48.0F) || !Float.isFinite(searchDistance)) {
            return -1;
        }
        int safe = ((int) Math.floor((double) searchDistance * 0.7071067811865475D) >> 4) - 2;
        return safe > 0 ? Math.min(safe, 1024) : -1;
    }

    /**
     * Fused single-read check: when {@code section} lies inside the inscribed cube of half-width
     * {@code safeBoxChunks} around {@code (originX, originY, originZ)}, returns its exact non-negative
     * 6-bit outward direction mask (skipping all float distance math and {@code CameraTransform}
     * reads); otherwise returns {@code -1} (including unconditionally when {@code safeBoxChunks == -1}).
     */
    static int outwardIfInsideSafeBox(
            int originX,
            int originY,
            int originZ,
            int safeBoxChunks,
            RenderSection section) {
        if (safeBoxChunks < 0) {
            return -1;
        }
        int rx = section.getChunkX() - originX;
        int ry = section.getChunkY() - originY;
        int rz = section.getChunkZ() - originZ;
        int inside = (safeBoxChunks + rx) | (safeBoxChunks - rx)
                | (safeBoxChunks + ry) | (safeBoxChunks - ry)
                | (safeBoxChunks + rz) | (safeBoxChunks - rz);
        if (inside < 0) {
            return -1;
        }
        return (((~(-rx) >> 31) & 16) | ((~rx >> 31) & 32)
                | ((~(-ry) >> 31) & 1) | ((~ry >> 31) & 2)
                | ((~(-rz) >> 31) & 4) | ((~rz >> 31) & 8));
    }

    final class State {
        private static final boolean FAST_WITH_INCOMING =
                Boolean.parseBoolean(System.getProperty(WITH_INCOMING_PROPERTY, "true"));
        private static final boolean FAST_NO_INCOMING =
                Boolean.parseBoolean(System.getProperty(NO_INCOMING_PROPERTY, "true"));

        private State() {}

        public static boolean isWithIncomingEnabled() {
            return FAST_WITH_INCOMING;
        }

        public static boolean isNoIncomingEnabled() {
            return FAST_NO_INCOMING;
        }
    }
}
