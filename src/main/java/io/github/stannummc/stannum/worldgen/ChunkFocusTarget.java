package io.github.stannummc.stannum.worldgen;

public interface ChunkFocusTarget {
    void stannum$useFocus(ChunkWorkFocus focus);

    default ChunkWorkFocus stannum$focus() {
        return null;
    }
}
