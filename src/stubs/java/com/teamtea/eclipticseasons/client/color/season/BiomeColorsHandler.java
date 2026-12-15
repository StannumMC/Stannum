package com.teamtea.eclipticseasons.client.color.season;

import com.teamtea.eclipticseasons.api.constant.solar.color.leaves.LeaveColor;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;

public class BiomeColorsHandler {
    public static final ColorResolver GRASS_COLOR = BiomeColorsHandler::lambda$static$0;
    public static final ColorResolver FOLIAGE_COLOR = BiomeColorsHandler::lambda$static$1;

    public static int getSpruceColor(BlockState state, BlockAndTintGetter getter, BlockPos pos, int tintIndex) {
        return 0;
    }

    public static int getBirchColor(BlockState state, BlockAndTintGetter getter, BlockPos pos, int tintIndex) {
        return 0;
    }

    public static int getMangroveColor(BlockState state, BlockAndTintGetter getter, BlockPos pos, int tintIndex) {
        return 0;
    }

    public static int getLeavesColor(int original, LeaveColor[] colors, BlockPos pos) {
        return original;
    }

    private static int fixColor(LeaveColor[] colors, BlockPos pos,
                                com.teamtea.eclipticseasons.api.constant.solar.SolarTerm solarTerm, int color) {
        return color;
    }

    private static int lambda$static$0(Biome biome, double x, double z) {
        return biome.m_47464_(x, z);
    }

    private static int lambda$static$1(Biome biome, double x, double z) {
        return biome.m_47542_();
    }
}
