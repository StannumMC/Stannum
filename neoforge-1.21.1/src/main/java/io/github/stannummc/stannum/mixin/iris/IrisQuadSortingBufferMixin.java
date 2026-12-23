package io.github.stannummc.stannum.mixin.iris;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(MeshData.class)
public interface IrisQuadSortingBufferMixin {
    @Accessor("indexBuffer")
    void stannum$setIndexBuffer(ByteBufferBuilder.Result result);
}
