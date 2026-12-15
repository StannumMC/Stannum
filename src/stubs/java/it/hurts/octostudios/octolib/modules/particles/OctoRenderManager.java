package it.hurts.octostudios.octolib.modules.particles;

import java.util.Queue;

public class OctoRenderManager {
    public static <B extends RenderBuffer<P, B>, P extends RenderProvider<P, B>> B getOrCreateBuffer(P provider) {
        throw new AssertionError();
    }

    public static Queue<RenderProvider<?, ?>> getProviders() {
        throw new AssertionError();
    }
}
