package io.github.stannummc.stannum.mixin.skinlayers;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.stannummc.stannum.compat.SkinVertexSink;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(value = BufferBuilder.class, remap = false)
abstract class StandardSkinBufferMixin implements SkinVertexSink {
    @Shadow @Final private VertexFormat format;
    @Shadow @Final private VertexFormat.Mode mode;
    @Shadow @Final private int vertexSize;
    @Shadow @Final private boolean fastFormat;
    @Shadow @Final private boolean fullFormat;
    @Shadow private boolean building;
    @Shadow private int elementsToFill;

    @Override public boolean stannum$compactSkinFormat() {
        return building && fastFormat && fullFormat && elementsToFill == 0 && vertexSize == 36
                && format == DefaultVertexFormat.NEW_ENTITY && mode == VertexFormat.Mode.QUADS;
    }
}
