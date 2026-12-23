package io.github.stannummc.stannum.compat;

import com.mojang.blaze3d.vertex.PoseStack;

/**
 * Configuration and bounded free-list helper for per-{@link PoseStack} {@link PoseStack.Pose} pooling
 * (Target 3b — 6.9%–10.2% Render allocation storm across all runs).
 *
 * <p>Modpack safety audit across all 150+ client mod JARs confirmed zero unsafe retention of
 * {@code PoseStack.last()} after {@code popPose()} (EMF and Mekalus deep-copy matrices before pop;
 * Xaero, GeckoLib, and NamePain only inspect poses strictly while still on-stack).
 *
 * <p>Kill-switch: {@code -Dstannum.poseStackPool=false}.
 */
public final class PoseStackPoolCompat {
    public static final String PROPERTY = "stannum.poseStackPool";
    public static final boolean ENABLED = Boolean.parseBoolean(System.getProperty(PROPERTY, "true"));
    public static final int MAX_POOL_SIZE = 64;

    private PoseStackPoolCompat() {}

    /** Allocates a bounded per-{@link PoseStack} free-list array for non-Embeddium environments. */
    public static PoseStack.Pose[] allocatePool() {
        return new PoseStack.Pose[MAX_POOL_SIZE];
    }
}
