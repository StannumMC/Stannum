package io.github.stannummc.stannum.mixin.vanilla;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

@Mixin(value = ClientLevel.class, remap = false)
abstract class ClientFallbackBiomeMixin {
    @Unique private volatile Map.Entry<RegistryAccess, Holder<Biome>> stannum$fallbackBiome;

    @Inject(method = "m_203675_(III)Lnet/minecraft/core/Holder;", at = @At("HEAD"), cancellable = true)
    private void stannum$cachedFallbackBiome(int x, int y, int z, CallbackInfoReturnable<Holder<Biome>> result) {
        RegistryAccess access = ((ClientLevel) (Object) this).m_9598_();
        if (!(access instanceof RegistryAccess.Frozen)) {
            return;
        }
        var cached = stannum$fallbackBiome;
        if (cached == null || cached.getKey() != access) {
            Holder<Biome> biome = access.m_175515_(Registries.f_256952_).m_246971_(Biomes.f_48202_);
            cached = Map.entry(access, biome);
            stannum$fallbackBiome = cached;
        }
        result.setReturnValue(cached.getValue());
    }
}
