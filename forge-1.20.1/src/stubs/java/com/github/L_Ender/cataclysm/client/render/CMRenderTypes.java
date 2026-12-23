package com.github.L_Ender.cataclysm.client.render;

import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderType;

public abstract class CMRenderTypes extends RenderType {
    private CMRenderTypes(String name, VertexFormat format, VertexFormat.Mode mode,
                          int bufferSize, boolean affectsCrumbling, boolean sortOnUpload,
                          Runnable setupState, Runnable clearState) {
        super(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload, setupState, clearState);
    }
}
