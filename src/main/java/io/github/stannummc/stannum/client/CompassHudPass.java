package io.github.stannummc.stannum.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;

import java.util.ArrayDeque;
import java.util.function.Consumer;

/** Replay the compass draw after the last overlay, preserving its foreground layering. */
public final class CompassHudPass {
    private static final ArrayDeque<CompassHudPass> PENDING = new ArrayDeque<>(2);
    private static GuiGraphics currentFrame;

    private final Consumer<RenderGuiOverlayEvent.Post> draw;
    private RenderGuiOverlayEvent.Post lastOverlay;

    public CompassHudPass(Consumer<RenderGuiOverlayEvent.Post> draw) {
        this.draw = draw;
    }

    public boolean defer(RenderGuiOverlayEvent.Post overlay) {
        if (currentFrame == null || overlay.getGuiGraphics() != currentFrame) {
            return false;
        }
        if (lastOverlay == null) {
            PENDING.addLast(this);
        }
        lastOverlay = overlay;
        return true;
    }

    public static void onGuiPre(RenderGuiEvent.Pre event) {
        CompassHudPass pending;
        while ((pending = PENDING.pollFirst()) != null) {
            pending.lastOverlay = null;
        }
        currentFrame = event.getGuiGraphics();
    }

    public static void onGuiPost(RenderGuiEvent.Post event) {
        if (currentFrame == null || currentFrame != event.getGuiGraphics()) {
            return;
        }
        currentFrame = null;
        CompassHudPass pass;
        while ((pass = PENDING.pollFirst()) != null) {
            var overlay = pass.lastOverlay;
            pass.lastOverlay = null;
            // Clear the current frame before replay so the original handler runs directly.
            pass.draw.accept(overlay);
        }
    }
}
