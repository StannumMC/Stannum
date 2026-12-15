package com.teamtea.eclipticseasons.common.core.map;

import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.IdentityHashMap;
import java.util.Map;

public class MapChecker {
    public static Map<BlockState, Integer> blockTypeCache = new IdentityHashMap<>();

    public static boolean isValidDimension(Level level) {
        return false;
    }
}
