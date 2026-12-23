package io.github.stannummc.stannum.natives;

import io.netty.util.internal.PlatformDependent;

import java.nio.ByteBuffer;

/** Both distributions include Netty. Dedicated servers do not ship LWJGL. */
final class BufferAddress {
    private BufferAddress() {}

    static boolean available() {
        return PlatformDependent.hasUnsafe();
    }

    static long of(ByteBuffer buffer) {
        return available() && buffer.isDirect() ? PlatformDependent.directBufferAddress(buffer) : 0L;
    }
}
