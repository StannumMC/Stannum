package io.github.stannummc.stannum.compat;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import net.irisshaders.iris.vertices.IrisVertexFormats;

import java.nio.ByteBuffer;

/** Writes the trailing entity attributes before Iris calculates normals and tangents. */
public final class ShaderEntityVertexTail {
    public static final int SIZE = 20;

    private ShaderEntityVertexTail() {}

    public static boolean tryWrite(VertexFormat format, VertexFormatElement element, ByteBuffer buffer, int offset) {
        if (offset < 0 || offset > buffer.limit() - SIZE || !Layout.MATCHES
                || format != IrisVertexFormats.ENTITY || element != IrisVertexFormats.ENTITY_ID_ELEMENT) {
            return false;
        }
        var state = CapturedRenderingState.INSTANCE;
        write(buffer, offset, (short) state.getCurrentRenderedEntity(),
                (short) state.getCurrentRenderedBlockEntity(), (short) state.getCurrentRenderedItem());
        return true;
    }

    private static boolean matchesLayout(VertexFormat format) {
        var elements = format.m_86023_();
        return format.m_86020_() == 56 && elements.size() == 11
                && elements.get(0) == DefaultVertexFormat.f_85804_
                && elements.get(7) == IrisVertexFormats.ENTITY_ID_ELEMENT && elements.get(7).m_86050_() == 6
                && elements.get(8) == IrisVertexFormats.MID_TEXTURE_ELEMENT && elements.get(8).m_86050_() == 8
                && elements.get(9) == IrisVertexFormats.TANGENT_ELEMENT && elements.get(9).m_86050_() == 4
                && elements.get(10).m_86048_() == VertexFormatElement.Usage.PADDING && elements.get(10).m_86050_() == 2;
    }

    static void write(ByteBuffer buffer, int offset, short entity, short blockEntity, short item) {
        buffer.putShort(offset, entity);
        buffer.putShort(offset + 2, blockEntity);
        buffer.putShort(offset + 4, item);
        buffer.putLong(offset + 6, 0L);
        buffer.putInt(offset + 14, 0);
    }

    private static final class Layout {
        private static final boolean MATCHES = matchesLayout(IrisVertexFormats.ENTITY);
    }
}
