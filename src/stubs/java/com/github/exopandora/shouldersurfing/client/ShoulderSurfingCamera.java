package com.github.exopandora.shouldersurfing.client;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

public class ShoulderSurfingCamera {
    public static boolean hasNoCollision(BlockState state, BlockGetter level, BlockPos pos) {
        return false;
    }
}
