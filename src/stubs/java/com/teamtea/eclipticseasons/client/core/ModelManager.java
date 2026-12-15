package com.teamtea.eclipticseasons.client.core;

import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

public class ModelManager {
    public static boolean shouldCutoutMipped(BlockState state) {
        return false;
    }

    public static List<BakedQuad> cancelTop(BakedModel model, BlockAndTintGetter blockAndTintGetter,
                                            BlockState state, BlockPos pos, Direction direction,
                                            RandomSource random, long seed, List<BakedQuad> quads) {
        return quads;
    }

    public static BakedModel findModel(BlockAndTintGetter blockAndTintGetter, BlockPos pos,
                                       BlockState state, RandomSource random) {
        return null;
    }
}
