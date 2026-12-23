package io.github.stannummc.stannum.mixin.vanilla;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import io.github.stannummc.stannum.compat.EntityBatch;
import org.lwjgl.system.MemoryUtil;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/** Iris owns the entity IDs, quad boundaries, mid-UV, normals and tangents. */
@Mixin(BufferBuilder.class)
abstract class ShaderVertexTailMixin implements EntityBatch.ShaderOutput {
    @Shadow @Final private VertexFormat format;
    @Shadow private long vertexPointer;
    @Shadow private int elementsToFill;
    @Shadow public abstract VertexConsumer addVertex(float x, float y, float z);
    @Unique private boolean stannum$extended;
    @Unique private static final int STANNUM_ATTRIBUTES = VertexFormatElement.COLOR.mask()
            | VertexFormatElement.UV0.mask() | VertexFormatElement.UV1.mask()
            | VertexFormatElement.UV2.mask() | VertexFormatElement.NORMAL.mask();

    @Inject(method = "<init>", at = @At("RETURN"))
    private void stannum$checkFormat(CallbackInfo ci) {
        stannum$extended = format.getVertexSize() == 54
                && format.getOffset(VertexFormatElement.POSITION) == 0
                && format.getOffset(VertexFormatElement.COLOR) == 12
                && format.getOffset(VertexFormatElement.UV0) == 16
                && format.getOffset(VertexFormatElement.UV1) == 24
                && format.getOffset(VertexFormatElement.UV2) == 28
                && format.getOffset(VertexFormatElement.NORMAL) == 32
                && format.getElementAttributeNames().equals(List.of("Position", "Color", "UV0", "UV1", "UV2",
                        "Normal", "iris_Entity", "mc_midTexCoord", "at_tangent"));
    }

    @Override
    public boolean stannum$extendedEntity() {
        return stannum$extended && (elementsToFill & STANNUM_ATTRIBUTES) == 0;
    }

    @Override
    public void stannum$appendExtended(long address, int count) {
        for (int i = 0; i < count; i++, address += 36) {
            // Advancing the builder here lets Iris finish the previous quad and obtain a fresh pointer.
            addVertex(MemoryUtil.memGetFloat(address), MemoryUtil.memGetFloat(address + 4),
                    MemoryUtil.memGetFloat(address + 8));
            MemoryUtil.memCopy(address + 12, vertexPointer + 12, 23);
            elementsToFill &= ~STANNUM_ATTRIBUTES;
        }
    }
}
