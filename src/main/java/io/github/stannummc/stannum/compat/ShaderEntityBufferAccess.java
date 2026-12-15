package io.github.stannummc.stannum.compat;

import io.github.stannummc.stannum.compat.oculus.OculusCompat;

import com.mojang.blaze3d.vertex.VertexFormat;

/**
 * Direct off-heap quad reservation interface mixed into {@code BufferBuilder}
 * (alongside {@link TacZModelBuffer}) with zero Iris/Oculus class dependencies.
 */
public interface ShaderEntityBufferAccess {
    /**
     * Verifies all {@code BufferBuilder} invariants (building, non-indexOnly, no default color,
     * elementIndex == 0, currentElement == POSITION, QUADS mode, exact expected format, direct
     * little-endian ByteBuffer) and reserves space for {@code vertices} (a multiple of 4) plus
     * one spare vertex. Returns native memory address or {@code 0L} on any mismatch.
     */
    long stannum$reserveQuads(VertexFormat expectedFormat, int stride, int vertices);

    /** Advances {@code nextElementByte} and {@code vertices} after writing {@code vertices} full vertices. */
    void stannum$commitQuads(int stride, int vertices);
}
