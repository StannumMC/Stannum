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
