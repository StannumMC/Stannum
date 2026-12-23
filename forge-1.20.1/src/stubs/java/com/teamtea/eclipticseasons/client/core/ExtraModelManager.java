package com.teamtea.eclipticseasons.client.core;

import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;

import java.util.IdentityHashMap;
import java.util.Map;

public class ExtraModelManager {
    public static Map<BlockState, BakedModel> snowyModelsCache = new IdentityHashMap<>();
    public static Map<BlockState, BakedModel> snowyModelsCache2 = new IdentityHashMap<>();

    public static BakedModel shouldRenderedWithSnowInside(BlockAndTintGetter blockAndTintGetter, BlockPos pos,
                                                          BlockState state, BlockPos.MutableBlockPos mutablePos) {
        return null;
    }

    public static BlockState shouldBlockAsSnowyState(BlockState state, BlockAndTintGetter blockAndTintGetter,
                                                     BlockPos.MutableBlockPos mutablePos) {
        return state;
    }
}
