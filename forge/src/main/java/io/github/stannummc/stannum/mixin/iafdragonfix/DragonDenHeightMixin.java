package io.github.stannummc.stannum.mixin.iafdragonfix;

import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = "com.iafdragonfix.structure.DragonDenPiece", remap = false)
abstract class DragonDenHeightMixin {
    @Shadow private int resolveCaveY(WorldGenLevel level, ChunkGenerator generator) {
        throw new AssertionError();
    }

    @Unique private ChunkGenerator stannum$heightGenerator;
    @Unique private RandomState stannum$heightRandomState;
    @Unique private int stannum$heightMinY;
    @Unique private int stannum$heightWorldHeight;
    @Unique private int stannum$caveY;

    @Redirect(method = "resolveCenter", at = @At(value = "INVOKE",
            target = "Lcom/iafdragonfix/structure/DragonDenPiece;resolveCaveY(Lnet/minecraft/world/level/WorldGenLevel;Lnet/minecraft/world/level/chunk/ChunkGenerator;)I"))
    private int stannum$resolveCaveHeightOnce(@Coerce Object piece, WorldGenLevel level, ChunkGenerator generator) {
        if (!(level instanceof WorldGenRegion) || generator.getClass() != NoiseBasedChunkGenerator.class) {
            return resolveCaveY(level, generator);
        }
        RandomState randomState = level.m_6018_().m_7726_().m_214994_();
        int minY = level.m_141937_();
        int worldHeight = level.m_141928_();
        synchronized (this) {
            if (stannum$heightGenerator != generator || stannum$heightRandomState != randomState
                    || stannum$heightMinY != minY || stannum$heightWorldHeight != worldHeight) {
                // Each intersecting chunk uses the same piece and the same base-terrain height query.
                stannum$caveY = resolveCaveY(level, generator);
                stannum$heightGenerator = generator;
                stannum$heightRandomState = randomState;
                stannum$heightMinY = minY;
                stannum$heightWorldHeight = worldHeight;
            }
            return stannum$caveY;
        }
    }
}
