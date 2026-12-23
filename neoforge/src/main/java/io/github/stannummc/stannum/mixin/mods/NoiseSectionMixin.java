package io.github.stannummc.stannum.mixin.mods;

import io.github.stannummc.stannum.worldgen.SectionBiomes;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "cn.star.noise_boost.noise.FastBiomeGen", remap = false)
abstract class NoiseSectionMixin {
    @Shadow
    private static void storeBiomes(LevelChunkSection section, Holder<Biome>[] palette, byte[] cells, int size) {
        throw new AssertionError();
    }

    @Inject(method = "populateBiomes(Lnet/minecraft/world/level/chunk/LevelChunkSection;"
            + "Lnet/minecraft/world/level/biome/BiomeResolver;Lnet/minecraft/world/level/biome/Climate$Sampler;"
            + "III[Lnet/minecraft/core/Holder;[B)V", at = @At("HEAD"), cancellable = true)
    private static void stannum$fill(LevelChunkSection section, BiomeResolver resolver, Climate.Sampler sampler,
                                      int x, int y, int z, Holder<Biome>[] palette, byte[] cells, CallbackInfo ci) {
        if (palette == null || cells == null || palette.length < 64 || cells.length < 64) return;
        int size = SectionBiomes.fill(resolver, sampler, x, y, z, palette, cells);
        storeBiomes(section, palette, cells, size);
        ci.cancel();
    }
}
