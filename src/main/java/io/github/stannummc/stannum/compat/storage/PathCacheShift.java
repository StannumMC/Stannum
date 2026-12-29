package io.github.stannummc.stannum.compat.storage;

/** Only the mapping between 5x5x5 indices is shared. Each job keeps both original arrays. */
public final class PathCacheShift {
    private static final int COUNT = 125;
    private static final byte[] DESTINATIONS = destinations();

    private PathCacheShift() {}

    private static byte[] destinations() {
        byte[] result = new byte[729 * COUNT];
        for (int dz = -4; dz <= 4; dz++) {
            for (int dy = -4; dy <= 4; dy++) {
                for (int dx = -4; dx <= 4; dx++) {
                    int offset = offset(dx, dy, dz);
                    for (int i = 0; i < COUNT; i++) {
                        int x = i % 5 + dx;
                        int y = (i / 5) % 5 + dy;
                        int z = i / 25 + dz;
                        result[offset + i] = (byte) ((x | y | z) < 0 || x >= 5 || y >= 5 || z >= 5
                                ? -1 : x + 5 * y + 25 * z);
                    }
                }
            }
        }
        return result;
    }

    private static int offset(int dx, int dy, int dz) {
        return (364 + dx + 9 * dy + 81 * dz) * COUNT;
    }

    public static boolean move(Object[] states, Object[] exchange, int dx, int dy, int dz) {
        if (states == null || exchange == null || states == exchange || states.getClass() != exchange.getClass()
                || states.length != COUNT || exchange.length != COUNT
                || dx < -4 || dx > 4 || dy < -4 || dy > 4 || dz < -4 || dz > 4) return false;
        int offset = offset(dx, dy, dz);
        for (int i = 0; i < COUNT; i++) {
            Object state = states[i];
            if (state != null) {
                states[i] = null;
                int next = DESTINATIONS[offset + i];
                if (next >= 0) exchange[next] = state;
            }
        }
        return true;
    }
}
