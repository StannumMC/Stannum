package io.github.stannummc.stannum.mixin.vanilla;

import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(value = WorldGenRegion.class, remap = false)
abstract class WorldGenRegionBiomeMixin implements WorldGenLevel {
    @Shadow public abstract ChunkAccess m_6522_(int x, int z, ChunkStatus requiredStatus, boolean nonNull);
    @Shadow public abstract Holder<Biome> m_203675_(int quartX, int quartY, int quartZ);

    @Unique private long[] stannum$biomeKeys;
    @Unique private Holder<Biome>[] stannum$biomeValues;

    @Override
    public Holder<Biome> m_203495_(int quartX, int quartY, int quartZ) {
        if (((quartX + 0x800000) & ~0xFFFFFF) == 0
                && ((quartZ + 0x800000) & ~0xFFFFFF) == 0
                && ((quartY + 0x4000) & ~0x7FFF) == 0) {
            // Parity index (0..7) guarantees all 8 corners of any 2x2x2 quart cube never collide.
            int slot = (quartX & 1) | ((quartY & 1) << 1) | ((quartZ & 1) << 2);
            long packedKey = Long.MIN_VALUE
                    | ((quartX & 0xFFFFFFL) << 39)
                    | ((quartZ & 0xFFFFFFL) << 15)
                    | (quartY & 0x7FFFL);
            long[] keys = this.stannum$biomeKeys;
            Holder<Biome>[] values = this.stannum$biomeValues;
            if (keys == null) {
                keys = new long[8];
                @SuppressWarnings("unchecked")
                Holder<Biome>[] created = (Holder<Biome>[]) new Holder<?>[8];
                values = created;
                this.stannum$biomeKeys = keys;
                this.stannum$biomeValues = values;
            } else if (keys[slot] == packedKey) {
                return values[slot];
            }
            Holder<Biome> resolved = stannum$resolveNoiseBiome(quartX, quartY, quartZ);
            keys[slot] = packedKey;
            values[slot] = resolved;
            return resolved;
        }
        return stannum$resolveNoiseBiome(quartX, quartY, quartZ);
    }

    @Unique
    private Holder<Biome> stannum$resolveNoiseBiome(int quartX, int quartY, int quartZ) {
        ChunkAccess chunk = this.m_6522_(
                QuartPos.m_175406_(quartX),
                QuartPos.m_175406_(quartZ),
                ChunkStatus.f_62317_,
                false
        );
        return chunk != null ? chunk.m_203495_(quartX, quartY, quartZ) : this.m_203675_(quartX, quartY, quartZ);
    }
}
