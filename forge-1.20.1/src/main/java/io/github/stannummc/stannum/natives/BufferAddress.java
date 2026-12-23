package io.github.stannummc.stannum.natives;

import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;

final class BufferAddress {
    private BufferAddress() {}

    static boolean available() {
        return true;
    }

    static long of(ByteBuffer buffer) {
        return MemoryUtil.memAddress0(buffer);
    }
}
