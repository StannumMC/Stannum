package io.github.stannummc.stannum.compat;

public final class VoxelSamples {
    private static final boolean[][] SAMPLES = build();

    private VoxelSamples() {}

    public static boolean select(boolean[] result, int edges, int visible) {
        if (result == null || result.length != 14 || edges <= 0 || edges >= 64
                || visible <= 0 || (visible & ~edges) != 0) return false;
        int offset = (edges & (edges - 1)) == 0 ? 0 : 64;
        System.arraycopy(SAMPLES[offset + visible], 0, result, 0, 14);
        return true;
    }

    private static boolean[][] build() {
        // Bits are indices into the original ordered target array. Rows correspond to face bits 0..5.
        int[] single = {257, 2064, 513, 4098, 1025, 8196};
        int[] edge = {307, 2288, 665, 4198, 1075, 8396};
        boolean[][] result = new boolean[128][14];
        for (int row = 0; row < result.length; row++) {
            int selected = 0;
            for (int face = 0; face < 6; face++) {
                if ((row & (1 << face)) != 0) selected |= (row < 64 ? single : edge)[face];
            }
            for (int i = 0; i < 14; i++) result[row][i] = (selected & (1 << i)) != 0;
        }
        return result;
    }
}
