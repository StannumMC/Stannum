package io.github.stannummc.stannum.worldgen;

public final class ChunkWorkFocus {
    public static final long NO_PLAYER = Long.MIN_VALUE;
    private volatile long position = NO_PLAYER;

    public long position() {
        return position;
    }

    public void update(long position) {
        if (this.position != position) {
            this.position = position;
        }
    }

}
