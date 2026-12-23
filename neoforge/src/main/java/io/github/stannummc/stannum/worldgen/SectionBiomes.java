package io.github.stannummc.stannum.worldgen;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Climate;

/** Preserve resolver order and identity-based palette indices, including a null first entry. */
public final class SectionBiomes {
    private SectionBiomes() {}

    public static int fill(BiomeResolver resolver, Climate.Sampler sampler, int x, int y, int z,
                           Holder<Biome>[] palette, byte[] cells) {
        int size = 0;
        int lastIndex = -1;
        Holder<Biome> last = null;
        for (int dx = 0; dx < 4; dx++) {
            for (int dy = 0; dy < 4; dy++) {
                for (int dz = 0; dz < 4; dz++) {
                    var biome = resolver.getNoiseBiome(x + dx, y + dy, z + dz, sampler);
                    if (lastIndex < 0 || biome != last) {
                        int index = 0;
                        while (index < size && palette[index] != biome) index++;
                        if (index == size) palette[size++] = biome;
                        lastIndex = index;
                        last = biome;
                    }
                    cells[(dy << 4) | (dz << 2) | dx] = (byte) lastIndex;
                }
            }
        }
        return size;
    }
}
