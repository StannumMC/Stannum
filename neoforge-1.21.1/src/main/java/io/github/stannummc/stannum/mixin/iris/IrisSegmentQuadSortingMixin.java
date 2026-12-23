package io.github.stannummc.stannum.mixin.iris;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import com.mojang.blaze3d.vertex.VertexSorting;
import io.github.stannummc.stannum.compat.iris.IrisQuadCenterScratch;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets = "net.irisshaders.batchedentityrendering.impl.SegmentedBufferBuilder", remap = false)
abstract class IrisSegmentQuadSortingMixin {
    @Unique private IrisQuadCenterScratch stannum$centers;

    // Iris immediately discards this SortState. Meshes retained for re-sorting keep their own centroids.
    @Redirect(method = "lambda$getSegments$2", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/vertex/MeshData;sortQuads(Lcom/mojang/blaze3d/vertex/ByteBufferBuilder;Lcom/mojang/blaze3d/vertex/VertexSorting;)Lcom/mojang/blaze3d/vertex/MeshData$SortState;"))
    private MeshData.SortState stannum$sort(MeshData mesh, ByteBufferBuilder buffer, VertexSorting sorting) {
        var state = mesh.drawState();
        int count = state.vertexCount() / 4;
        int size = state.format().getVertexSize();
        if (!(mesh instanceof IrisQuadSortingBufferMixin access) || state.mode() != VertexFormat.Mode.QUADS
                || count <= 0 || count > IrisQuadCenterScratch.MAX_CENTERS || (state.vertexCount() & 3) != 0
                || size < 12 || (size & 3) != 0 || state.format().getOffset(VertexFormatElement.POSITION) != 0
                || !IrisQuadCenterScratch.builtIn(sorting)) return mesh.sortQuads(buffer, sorting);
        var data = mesh.vertexBuffer();
        if ((long) state.vertexCount() * size > data.remaining()) return mesh.sortQuads(buffer, sorting);

        if (stannum$centers == null) stannum$centers = new IrisQuadCenterScratch();
        var centers = stannum$centers.acquire(count);
        int offset = data.position();
        for (int i = 0; i < count; i++, offset += size * 4) {
            int end = offset + size * 2;
            centers[i].set((data.getFloat(offset) + data.getFloat(end)) * 0.5f,
                    (data.getFloat(offset + 4) + data.getFloat(end + 4)) * 0.5f,
                    (data.getFloat(offset + 8) + data.getFloat(end + 8)) * 0.5f);
        }
        var result = new MeshData.SortState(centers, state.indexType());
        access.stannum$setIndexBuffer(result.buildSortedIndexBuffer(buffer, sorting));
        return result;
    }
}
