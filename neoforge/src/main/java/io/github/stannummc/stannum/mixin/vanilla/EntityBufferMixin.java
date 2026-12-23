package io.github.stannummc.stannum.mixin.vanilla;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.stannummc.stannum.compat.EntityBatch;
import org.lwjgl.system.MemoryUtil;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(BufferBuilder.class)
abstract class EntityBufferMixin implements EntityBatch.Output {
    @Shadow @Final private ByteBufferBuilder buffer;
    @Shadow @Final private VertexFormat format;
    @Shadow @Final private VertexFormat.Mode mode;
    @Shadow @Final private int vertexSize;
    @Shadow private int vertices;
    @Shadow private long vertexPointer;
    @Shadow private int elementsToFill;
    @Shadow private boolean building;

    @Override
    public int stannum$stagingStride() {
        if (((Object) this).getClass() != BufferBuilder.class || !building || mode != VertexFormat.Mode.QUADS
                || vertices < 0 || vertices > Integer.MAX_VALUE / 56 - 24576) return 0;
        if ((Object) this instanceof EntityBatch.ShaderOutput shader && shader.stannum$extendedEntity()) return 36;
        if (elementsToFill != 0) return 0;
        if (format == DefaultVertexFormat.NEW_ENTITY && vertexSize == 36) return 36;
        return format == DefaultVertexFormat.POSITION_TEX && vertexSize == 20 ? 20 : 0;
    }

    @Override
    public void stannum$appendBatch(java.nio.ByteBuffer source, int offset, int count) {
        int stride = stannum$stagingStride();
        if (stride == 0 || count < 1 || count > 24576 || !source.isDirect() || offset < 0
                || offset > source.remaining() - count * stride) {
            throw new IllegalArgumentException("Invalid entity vertex batch");
        }
        long address = MemoryUtil.memAddress(source) + offset;
        if ((Object) this instanceof EntityBatch.ShaderOutput shader && shader.stannum$extendedEntity()) {
            shader.stannum$appendExtended(address, count);
            return;
        }
        int bytes = count * stride;
        long destination = buffer.reserve(bytes);
        MemoryUtil.memCopy(address, destination, bytes);
        vertexPointer = destination + bytes - stride;
        vertices += count;
    }
}
