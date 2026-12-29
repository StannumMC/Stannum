package io.github.stannummc.stannum.compat;

import io.github.stannummc.stannum.worldgen.FastCubicSampler;
import net.minecraft.core.Holder;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.Vec3;

import java.util.function.Function;

/** Only used for the three closed Alex's Caves fetchers. Never memoize biome or world reads. */
public final class CavesFogSampler {
    private CavesFogSampler() {}

    public static boolean supports(Vec3 point) {
        return FastCubicSampler.ENABLED && point != null && point.getClass() == Vec3.class;
    }

    public static Vec3 sample(LevelReader level, Vec3 point, Function<Holder<Biome>, Vec3> color) {
        var quart = point.m_82492_(2, 2, 2).m_82490_(0.25);
        var manager = level.m_7062_();
        return FastCubicSampler.sample(quart, (x, y, z) -> color.apply(manager.m_204210_(x, y, z)));
    }
}
