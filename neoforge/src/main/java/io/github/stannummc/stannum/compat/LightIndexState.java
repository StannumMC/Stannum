package io.github.stannummc.stannum.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.core.Vec3i;

/** A failed or reentrant rebuild must never be observed as a complete empty index. */
public final class LightIndexState {
    private static final Vec3i[] NONE = new Vec3i[0];
    private boolean empty;
    private boolean rebuilding;
    private volatile boolean unsupported;

    public void begin() {
        if (rebuilding || !RenderSystem.isOnRenderThread()) unsupported = true;
        rebuilding = true;
        empty = false;
    }

    public void reset() {
        if (!RenderSystem.isOnRenderThread()) unsupported = true;
        empty = false;
    }

    public void complete(Object[] entries, int[] indices, int count) {
        rebuilding = false;
        if (unsupported || count != 0 || entries == null || indices == null
                || entries.length != 1024 || indices.length != entries.length) return;
        for (int i = 0; i < entries.length; i++) {
            if (entries[i] != null || indices[i] != Integer.MAX_VALUE) return;
        }
        empty = true;
    }

    public static Vec3i[] offsets(Vec3i[] original, LightIndexState state) {
        return state != null && state.empty && !state.unsupported && RenderSystem.isOnRenderThread()
                ? NONE : original;
    }
}
