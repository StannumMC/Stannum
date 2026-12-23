package io.github.stannummc.stannum.compat;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

public final class ShaderEntityVertexTailSmokeTest {
    public static void main(String[] args) {
        for (var order : List.of(ByteOrder.LITTLE_ENDIAN, ByteOrder.BIG_ENDIAN)) {
            var original = ByteBuffer.allocateDirect(64).order(order);
            var optimized = ByteBuffer.allocateDirect(64).order(order);
            for (int i = 0; i < 64; i++) {
                original.put(i, (byte) (0x80 + i));
                optimized.put(i, (byte) (0x80 + i));
            }
            int offset = 17;
            short entity = -1;
            short blockEntity = 274;
            short item = -30412;
            original.putShort(offset, entity);
            original.putShort(offset + 2, blockEntity);
            original.putShort(offset + 4, item);
            original.putFloat(offset + 6, 0.0f);
            original.putFloat(offset + 10, 0.0f);
            original.putInt(offset + 14, 0);
            ShaderEntityVertexTail.write(optimized, offset, entity, blockEntity, item);
            check(original.equals(optimized), "Entity IDs, placeholders, padding and surrounding bytes must match");
            check(!ShaderEntityVertexTail.tryWrite(null, null, optimized, 46),
                    "An incomplete vertex must take the original path");
            check(original.equals(optimized), "Fallback must leave the buffer untouched");
        }
        System.out.println("PASS: Iris entity vertex extension keeps identical bytes in both byte orders.");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
