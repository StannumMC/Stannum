package io.github.stannummc.stannum.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;

/** Only the background of a single untextured Jade tooltip can own a batch. */
public final class JadeBatch {
    public interface Painter {
        void stannum$gradient(GuiGraphics graphics, float x, float y, float width, float height,
                              int start, int end, JadeBatch batch);
    }

    private static boolean active;
    private final BufferBuilder buffer;
    private boolean started;

    private JadeBatch(BufferBuilder buffer) {
        this.buffer = buffer;
    }

    public static JadeBatch open(Object helper, GuiGraphics gui, int[] border) {
        if (!(helper instanceof Painter) || !helper.getClass().getName().equals("snownee.jade.overlay.DisplayHelper")
                || border == null || border.length < 4 || gui == null || gui.getClass() != GuiGraphics.class
                || !RenderSystem.isOnRenderThread() || active || GameRenderer.m_172811_() == null) return null;
        PoseStack stack = gui.m_280168_();
        if (stack == null || stack.getClass() != PoseStack.class
                || stack.m_85850_().m_252922_().getClass() != Matrix4f.class) return null;
        var buffer = Tesselator.m_85913_().m_85915_();
        if (buffer.getClass() != BufferBuilder.class || buffer.m_85732_()) return null;
        var batch = new JadeBatch(buffer);
        active = true;
        return batch;
    }

    public BufferBuilder buffer() {
        if (!started) {
            started = true;
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShader(GameRenderer::m_172811_);
            buffer.m_166779_(VertexFormat.Mode.QUADS, DefaultVertexFormat.f_85815_);
        }
        return buffer;
    }

    public static void finish(JadeBatch batch) {
        if (batch == null) return;
        try {
            if (batch.started) BufferUploader.m_231202_(batch.buffer.m_231175_());
        } finally {
            release(batch);
        }
    }

    public static void release(JadeBatch batch) {
        if (batch == null) return;
        try {
            if (batch.started) {
                try {
                    if (batch.buffer.m_85732_()) {
                        var partial = batch.buffer.m_231168_();
                        if (partial != null) partial.m_231200_();
                    }
                } finally {
                    RenderSystem.disableBlend();
                }
            }
        } finally {
            active = false;
        }
    }
}
