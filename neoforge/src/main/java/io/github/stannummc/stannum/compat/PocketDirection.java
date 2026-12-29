package io.github.stannummc.stannum.compat;

import net.minecraft.core.Direction;

public final class PocketDirection {
    private static final Direction[] DIRECTIONS = Direction.values();

    private PocketDirection() {}

    public static Direction at(int index) {
        return DIRECTIONS[index];
    }
}
