package io.github.stannummc.stannum.worldgen;

import net.minecraft.util.Mth;

/** Packs each permutation byte with its successor for the two adjacent noise cell faces. */
public final class AdjacentNoisePermutation {
    private AdjacentNoisePermutation() {}

    public static char[] pack(byte[] permutation) {
        char[] pairs = new char[256];
        for (int i = 0; i < pairs.length; i++) {
            pairs[i] = (char) ((permutation[i] & 255) | (permutation[(i + 1) & 255] & 255) << 8);
        }
        return pairs;
    }

    public static double sample(char[] pairs, int x, int y, int z, double dx, double dy, double dz, double fadeYInput) {
        int xPair = pairs[x & 255];
        int leftY = pairs[((xPair & 255) + y) & 255];
        int rightY = pairs[((xPair >>> 8) + y) & 255];
        int lowerLeft = pairs[((leftY & 255) + z) & 255];
        int lowerRight = pairs[((rightY & 255) + z) & 255];
        int upperLeft = pairs[((leftY >>> 8) + z) & 255];
        int upperRight = pairs[((rightY >>> 8) + z) & 255];

        double nextX = dx - 1.0;
        double nextY = dy - 1.0;
        double nextZ = dz - 1.0;
        return Mth.m_14019_(Mth.m_14197_(dx), Mth.m_14197_(fadeYInput), Mth.m_14197_(dz),
                gradient(lowerLeft, dx, dy, dz), gradient(lowerRight, nextX, dy, dz),
                gradient(upperLeft, dx, nextY, dz), gradient(upperRight, nextX, nextY, dz),
                gradient(lowerLeft >>> 8, dx, dy, nextZ), gradient(lowerRight >>> 8, nextX, dy, nextZ),
                gradient(upperLeft >>> 8, dx, nextY, nextZ), gradient(upperRight >>> 8, nextX, nextY, nextZ));
    }

    private static double gradient(int hash, double x, double y, double z) {
        // The coefficient table keeps the arithmetic order and zero multiplications intact.
        int index = (hash & 15) * 3;
        return GRADIENTS[index] * x + GRADIENTS[index + 1] * y + GRADIENTS[index + 2] * z;
    }

    private static final byte[] GRADIENTS = {
         1,  1,  0, -1,  1,  0,  1, -1,  0, -1, -1,  0,
         1,  0,  1, -1,  0,  1,  1,  0, -1, -1,  0, -1,
         0,  1,  1,  0, -1,  1,  0,  1, -1,  0, -1, -1,
         1,  1,  0,  0, -1,  1, -1,  1,  0,  0, -1, -1
    };
}
