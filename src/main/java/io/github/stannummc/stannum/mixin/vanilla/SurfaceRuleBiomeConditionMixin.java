package io.github.stannummc.stannum.mixin.vanilla;

import io.github.stannummc.stannum.worldgen.SurfaceRuleBiomeConditionHelper;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import java.util.function.Predicate;

@Mixin(targets = {
        "net.minecraft.world.level.levelgen.SurfaceRules$BiomeConditionSource",
        "net.minecraft.world.level.levelgen.SurfaceRules$BiomeConditionSource$1BiomeCondition"
}, remap = false)
public abstract class SurfaceRuleBiomeConditionMixin implements SurfaceRuleBiomeConditionHelper.ConditionMemo {
    @Unique private Holder<Biome> stannum$lastHolder;
    @Unique private boolean stannum$lastResult;

    @Override
    public boolean stannum$evalBiome(Holder<Biome> holder, Predicate<ResourceKey<Biome>> predicate) {
        if (holder == this.stannum$lastHolder && holder != null) {
            return this.stannum$lastResult;
        }
        boolean result = holder.m_203425_(predicate);
        this.stannum$lastHolder = holder;
        this.stannum$lastResult = result;
        return result;
    }
}
