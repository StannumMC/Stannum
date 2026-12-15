package io.github.stannummc.stannum.compat.tacz;

public interface TacZModelBuffer {
    long stannum$reserveModelVertices(int vertices);

    void stannum$commitModelVertices(int vertices);
}
