package io.github.stannummc.stannum.compat;

import com.mojang.blaze3d.systems.RenderSystem;

public final class AnimationLodSlot {
    private AnimationLodSlot() {}

    public static void reset(ThreadLocal<?> slot, ThreadLocal<?> original) {
        if (slot == original && RenderSystem.isOnRenderThread()) {
            slot.set(null);
        } else {
            slot.remove();
        }
    }
}
