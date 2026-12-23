package io.github.stannummc.stannum.mixin.oculus;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexSorting;
import io.github.stannummc.stannum.compat.iris.IrisQuadSortingAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = "net.irisshaders.batchedentityrendering.impl.SegmentedBufferBuilder", remap = false)
abstract class IrisSegmentQuadSortingMixin {
    @Redirect(method = {"m_6299_", "getSegments", "getSegmentsForType"}, at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/vertex/BufferBuilder;m_277127_(Lcom/mojang/blaze3d/vertex/VertexSorting;)V"), require = 0)
    private void stannum$sortImmediately(BufferBuilder builder, VertexSorting sorting) {
        if ((Object) builder instanceof IrisQuadSortingAccess access) access.stannum$prepareSegmentSort(sorting);
        else builder.m_277127_(sorting);
    }
}
