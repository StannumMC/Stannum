package io.github.stannummc.stannum.worldgen;

import net.minecraft.world.level.chunk.PalettedContainer;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Random;
import java.util.function.IntUnaryOperator;

public final class ChunkPaletteRemapSmokeTest {
    public static void main(String[] args) throws Exception {
        var vanilla = PalettedContainer.class.getDeclaredMethod("m_198189_", int[].class, IntUnaryOperator.class);
        vanilla.setAccessible(true);
        var random = new Random(63);
        int[] indices = new int[4096];
        for (int i = 0; i < 256; i++) {
            for (int j = 0; j < indices.length; j++) {
                indices[j] = switch (i % 4) {
                    case 0 -> j % 11;
                    case 1 -> random.nextInt(7) * 256;
                    case 2 -> random.nextInt(16384);
                    default -> random.nextInt(25) - 5;
                };
            }
            var baseline = indices.clone();
            var optimized = indices.clone();
            var expectedIds = new LinkedHashMap<Integer, Integer>();
            var actualIds = new LinkedHashMap<Integer, Integer>();
            vanilla.invoke(null, baseline, (IntUnaryOperator) index -> expectedIds.computeIfAbsent(index, key -> expectedIds.size()));
            check(ChunkPaletteRemap.tryRemap(optimized, index -> actualIds.computeIfAbsent(index, key -> actualIds.size())),
                    "A block section missed the fast path");
            check(Arrays.equals(baseline, optimized) && expectedIds.equals(actualIds), "Palette output or insertion order changed");
        }
        check(!ChunkPaletteRemap.tryRemap(new int[64], index -> index), "A biome palette unexpectedly used the cache");
        try {
            Arrays.fill(indices, 1);
            ChunkPaletteRemap.tryRemap(indices, index -> { throw new IllegalArgumentException("test"); });
            throw new AssertionError("Mapper exception was swallowed");
        } catch (IllegalArgumentException expected) {
            check("test".equals(expected.getMessage()), "Unexpected mapper exception");
        }
        check(ChunkPaletteRemap.tryRemap(indices, index -> {
            check(!ChunkPaletteRemap.tryRemap(new int[4096], value -> value), "Reentrant mapping reused an active cache");
            return index;
        }), "The cache remained checked out after an exception");
        System.out.println("PASS: 256 mixed palettes match vanilla, including collisions, exception recovery and nested mapping.");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
