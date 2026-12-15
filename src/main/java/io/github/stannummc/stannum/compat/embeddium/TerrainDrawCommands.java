package io.github.stannummc.stannum.compat.embeddium;

import me.jellysquid.mods.sodium.client.gl.device.MultiDrawBatch;
import me.jellysquid.mods.sodium.client.model.quad.properties.ModelQuadFacing;
import me.jellysquid.mods.sodium.client.render.chunk.data.SectionRenderDataUnsafe;
import org.lwjgl.system.MemoryUtil;

public final class TerrainDrawCommands {
    private static final int FACE_MASK = (int) ((1L << ModelQuadFacing.COUNT) - 1L);

    private TerrainDrawCommands() {}

    /** Append the same subdraws in facing order. Each command retains its own base vertex and index range. */
    public static void append(MultiDrawBatch batch, long section, int visible, int indexMask) {
        int cursor = batch.size;
        int faces = visible & FACE_MASK;
        while (faces != 0) {
            int face = Integer.numberOfTrailingZeros(faces);
            faces &= faces - 1;
            long word = (long) cursor << 2;
            MemoryUtil.memPutInt(batch.pBaseVertex + word, SectionRenderDataUnsafe.getVertexOffset(section, face));
            MemoryUtil.memPutInt(batch.pElementCount + word, SectionRenderDataUnsafe.getElementCount(section, face));
            long indices = indexMask == 0 ? 0L : SectionRenderDataUnsafe.getIndexOffset(section, face) & indexMask;
            MemoryUtil.memPutAddress(batch.pElementPointer + ((long) cursor << 3), indices);
            cursor++;
        }
        batch.size = cursor;
    }
}
