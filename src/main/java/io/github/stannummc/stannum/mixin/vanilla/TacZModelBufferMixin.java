package io.github.stannummc.stannum.mixin.vanilla;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.DefaultedVertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import io.github.stannummc.stannum.compat.ShaderEntityBufferAccess;
import io.github.stannummc.stannum.compat.tacz.TacZModelBuffer;
import net.caffeinemc.mods.sodium.api.vertex.format.common.ModelVertex;
import org.lwjgl.system.MemoryUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

@Mixin(value = BufferBuilder.class, remap = false)
abstract class TacZModelBufferMixin extends DefaultedVertexConsumer implements TacZModelBuffer, ShaderEntityBufferAccess {
    @Unique
    private static final int STANNUM$MAX_QUAD_BATCH_VERTICES = 1024;

    @Shadow private ByteBuffer f_85648_;
    @Shadow private int f_85652_;
    @Shadow private int f_85654_;
    @Shadow private VertexFormatElement f_85655_;
    @Shadow private int f_85656_;
    @Shadow private VertexFormat f_85658_;
    @Shadow private VertexFormat.Mode f_85657_;
    @Shadow private boolean f_85661_;
    @Shadow private boolean f_166762_;

    @Shadow
    private void m_85722_(int bytes) {
        throw new AssertionError();
    }

    @Override
    public long stannum$reserveModelVertices(int vertices) {
        if (!f_85661_ || f_166762_ || f_85824_ || f_85656_ != 0
                || f_85657_ != VertexFormat.Mode.QUADS || f_85658_ != DefaultVertexFormat.f_85812_
                || vertices <= 0 || vertices > 256 || f_85652_ < 0
                || f_85648_ == null || !f_85648_.isDirect()) {
            return 0;
        }

        // Leave the same spare vertex as the normal end-vertex path.
        int bytes = (vertices + 1) * ModelVertex.STRIDE;
        long end = (long) f_85652_ + bytes;
        if (end > Integer.MAX_VALUE) {
            return 0;
        }
        if (end > f_85648_.capacity()) {
            m_85722_(bytes);
            if (end > f_85648_.capacity()) {
                return 0;
            }
        }
        return MemoryUtil.memAddress(f_85648_, f_85652_);
    }

    @Override
    public void stannum$commitModelVertices(int vertices) {
        f_85652_ += vertices * ModelVertex.STRIDE;
        f_85654_ += vertices;
    }

    @Override
    public long stannum$reserveQuads(VertexFormat expectedFormat, int stride, int vertices) {
        if (ByteOrder.nativeOrder() != ByteOrder.LITTLE_ENDIAN || expectedFormat == null || stride <= 0
                || vertices <= 0 || (vertices & 3) != 0 || vertices > STANNUM$MAX_QUAD_BATCH_VERTICES
                || !f_85661_ || f_166762_ || f_85824_
                || f_85656_ != 0 || f_85655_ != DefaultVertexFormat.f_85804_
                || f_85657_ != VertexFormat.Mode.QUADS || f_85658_ != expectedFormat
                || f_85652_ < 0 || f_85648_ == null || !f_85648_.isDirect()
                || f_85648_.order() != ByteOrder.LITTLE_ENDIAN) {
            return 0;
        }

        // Preserve the +1 spare vertex invariant expected by vanilla BufferBuilder.endVertex/ensureCapacity.
        long bytes = (long) (vertices + 1) * stride;
        if (bytes > Integer.MAX_VALUE) {
            return 0;
        }
        long end = (long) f_85652_ + bytes;
        if (end > Integer.MAX_VALUE) {
            return 0;
        }
        if (end > f_85648_.capacity()) {
            m_85722_((int) bytes);
            if (f_85648_ == null || !f_85648_.isDirect()
                    || f_85648_.order() != ByteOrder.LITTLE_ENDIAN
                    || end > f_85648_.capacity()) {
                return 0;
            }
        }
        return MemoryUtil.memAddress(f_85648_, f_85652_);
    }

    @Override
    public void stannum$commitQuads(int stride, int vertices) {
        if (stride <= 0 || vertices <= 0) {
            return;
        }
        f_85652_ += vertices * stride;
        f_85654_ += vertices;
    }
}
