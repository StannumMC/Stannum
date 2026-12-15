package io.github.stannummc.stannum.mixin.vanilla;

import io.github.stannummc.stannum.compat.BatchNoiseCompat;
import net.minecraft.world.level.levelgen.NoiseChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(value = NoiseChunk.class, remap = false)
abstract class BatchNoiseChunkAccessMixin implements BatchNoiseCompat.NoiseChunkAccess {
    @Shadow @Final int f_188719_;
    @Shadow @Final int f_188720_;
    @Shadow @Final int f_188723_;
    @Shadow @Final int f_188724_;
    @Shadow @Final int f_209169_;
    @Shadow @Final int f_209170_;
    @Shadow @Final int f_209171_;
    @Shadow private int f_209150_;
    @Shadow int f_209151_;
    @Shadow private int f_209152_;
    @Shadow int f_209153_;
    @Shadow int f_209154_;
    @Shadow int f_209155_;
    @Shadow long f_209156_;
    @Shadow long f_209157_;
    @Shadow int f_209158_;

    @Override
    public int stannum$cellCountY() {
        return f_188719_;
    }

    @Override
    public int stannum$cellNoiseMinY() {
        return f_188720_;
    }

    @Override
    public int stannum$firstNoiseX() {
        return f_188723_;
    }

    @Override
    public int stannum$firstNoiseZ() {
        return f_188724_;
    }

    @Override
    public int stannum$xzSize() {
        return f_209169_;
    }

    @Override
    public int stannum$cellWidth() {
        return f_209170_;
    }

    @Override
    public int stannum$cellHeight() {
        return f_209171_;
    }

    @Override
    public int stannum$cellStartBlockX() {
        return f_209150_;
    }

    @Override
    public int stannum$cellStartBlockY() {
        return f_209151_;
    }

    @Override
    public int stannum$cellStartBlockZ() {
        return f_209152_;
    }

    @Override
    public int stannum$inCellX() {
        return f_209153_;
    }

    @Override
    public int stannum$inCellZ() {
        return f_209155_;
    }

    @Override
    public long stannum$arrayInterpolationCounter() {
        return f_209157_;
    }

    @Override
    public void stannum$finishSliceFill(int lastCellStartBlockY, int count, int lastArrayIndex) {
        this.f_209151_ = lastCellStartBlockY;
        this.f_209156_ += count;
        this.f_209154_ = 0;
        this.f_209158_ = lastArrayIndex;
    }

    @Override
    public void stannum$finishCellFill(int lastInCellX, int lastInCellZ, int count) {
        this.f_209154_ = 0;
        this.f_209153_ = lastInCellX;
        this.f_209155_ = lastInCellZ;
        this.f_209158_ = count;
    }
}
