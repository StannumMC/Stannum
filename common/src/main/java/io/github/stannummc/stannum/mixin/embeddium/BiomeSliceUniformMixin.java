package io.github.stannummc.stannum.mixin.embeddium;

import io.github.stannummc.stannum.compat.UniformBiomeSliceAccess;
import me.jellysquid.mods.sodium.client.world.biome.BiomeSlice;
import me.jellysquid.mods.sodium.client.world.cloned.ChunkRenderContext;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = BiomeSlice.class, remap = false)
abstract class BiomeSliceUniformMixin implements UniformBiomeSliceAccess {
    @Shadow @Final private Holder<Biome>[] biomes;

    @Unique private Holder<Biome> stannum$uniformBiome;

    @Override
    public Holder<Biome> stannum$getUniformBiome() {
        return this.stannum$uniformBiome;
    }

    @Inject(method = "update(Lnet/minecraft/client/multiplayer/ClientLevel;"
            + "Lme/jellysquid/mods/sodium/client/world/cloned/ChunkRenderContext;)V",
            at = @At("HEAD"))
    private void stannum$resetUniformBiome(ClientLevel level, ChunkRenderContext context,
                                           CallbackInfo callback) {
        this.stannum$uniformBiome = null;
    }

    @Inject(method = "update(Lnet/minecraft/client/multiplayer/ClientLevel;"
            + "Lme/jellysquid/mods/sodium/client/world/cloned/ChunkRenderContext;)V",
            at = @At(value = "INVOKE",
                    target = "Lme/jellysquid/mods/sodium/client/world/biome/BiomeSlice;"
                            + "copyBiomeData(Lnet/minecraft/world/level/Level;"
                            + "Lme/jellysquid/mods/sodium/client/world/cloned/ChunkRenderContext;)V",
                    shift = At.Shift.AFTER),
            cancellable = true)
    private void stannum$detectUniformSlice(ClientLevel level, ChunkRenderContext context,
                                            CallbackInfo callback) {
        Holder<Biome>[] array = this.biomes;
        if (array == null || array.length == 0) {
            return;
        }
        Holder<Biome> first = array[0];
        if (first == null) {
            return;
        }
        for (int i = 1, n = array.length; i < n; i++) {
            if (array[i] != first) {
                return;
            }
        }
        this.stannum$uniformBiome = first;
        callback.cancel();
    }

    @Inject(method = "getBiome(III)Lnet/minecraft/core/Holder;", at = @At("HEAD"), cancellable = true)
    private void stannum$fastUniformBiome(int x, int y, int z,
                                          CallbackInfoReturnable<Holder<Biome>> callback) {
        Holder<Biome> uniform = this.stannum$uniformBiome;
        if (uniform != null) {
            callback.setReturnValue(uniform);
        }
    }
}
