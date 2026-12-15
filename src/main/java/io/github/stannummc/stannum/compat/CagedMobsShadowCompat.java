package io.github.stannummc.stannum.compat;

import io.github.stannummc.stannum.compat.oculus.OculusShadowState;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.extensions.IForgeBlockEntity;

/**
 * Runtime guards for shadow-pass BlockEntity rendering:
 * <ol>
 *   <li>Skips rendering miniature Caged Mobs inner entities/pads during Oculus/Mekalus shadow passes
 *       ({@code -Dstannum.cagedMobsShadowCull=false} to disable). The cage block itself still
 *       casts its full baked-terrain shadow, and main-pass visuals are untouched.</li>
 *   <li>Restores Iris/Oculus {@code entityShadowDistanceMultiplier} distance culling for
 *       BlockEntities on the Embeddium/Sodium shadow path ({@code -Dstannum.shadowBerEntityDistance=false}
 *       to disable), which Mekalus's Sodium bridge omits when {@code entityShadowDistanceMultiplier < 1.0}.</li>
 * </ol>
 */
public final class CagedMobsShadowCompat {
    public static final String CAGED_MOBS_PROPERTY = "stannum.cagedMobsShadowCull";
    public static final String SHADOW_BER_DIST_PROPERTY = "stannum.shadowBerEntityDistance";

    private static final boolean CAGED_MOBS_ENABLED =
            Boolean.parseBoolean(System.getProperty(CAGED_MOBS_PROPERTY, "true"));
    private static final boolean SHADOW_BER_DIST_ENABLED =
            Boolean.parseBoolean(System.getProperty(SHADOW_BER_DIST_PROPERTY, "true"));

    // Render-thread active shadow entity distance window (<= 0 means inactive / no extra culling).
    private static double activeShadowBerMaxDist = -1.0D;
    private static double activeShadowCamX;
    private static double activeShadowCamY;
    private static double activeShadowCamZ;

    private CagedMobsShadowCompat() {}

    public static boolean isCagedMobsCullEnabled() {
        return CAGED_MOBS_ENABLED;
    }

    public static boolean isShadowBerDistanceEnabled() {
        return SHADOW_BER_DIST_ENABLED;
    }

    /**
     * Called at the head of {@code com.corgam.cagedmobs.blocks.mob_cage.MobCageRenderer.render}.
     * Returns {@code true} only during an active Oculus/Mekalus shadow pass.
     */
    public static boolean shouldSkipCagedMobRender() {
        return CAGED_MOBS_ENABLED && OculusShadowState.isShadowPass();
    }

    /**
     * Activates conservative shadow entity-distance culling for the duration of
     * {@code ShadowRenderingState.renderBlockEntities(...)}, matching Iris's vanilla
     * {@code ShadowRenderer.renderBlockEntities} BoxCuller behavior when the shader pack sets
     * {@code entityShadowDistanceMultiplier} in {@code (0, 1)}.
     */
    public static void beginShadowBlockEntityDistance(
            boolean hasEntityFrustum,
            float halfPlaneLength,
            float renderDistanceMultiplier,
            float entityShadowDistanceMultiplier,
            double camX,
            double camY,
            double camZ) {
        if (!SHADOW_BER_DIST_ENABLED || !hasEntityFrustum
                || !(entityShadowDistanceMultiplier > 0.0F && entityShadowDistanceMultiplier < 1.0F)) {
            activeShadowBerMaxDist = -1.0D;
            return;
        }
        double effectiveHalfPlane;
        if (renderDistanceMultiplier < 0.0F) {
            effectiveHalfPlane = IrisDistanceBridge.userShadowDistanceBlocks();
        } else {
            effectiveHalfPlane = (double) halfPlaneLength * (double) renderDistanceMultiplier;
        }
        double maxDist = effectiveHalfPlane * (double) entityShadowDistanceMultiplier;
        if (Double.isFinite(maxDist) && maxDist > 0.0D) {
            activeShadowCamX = camX;
            activeShadowCamY = camY;
            activeShadowCamZ = camZ;
            activeShadowBerMaxDist = maxDist;
        } else {
            activeShadowBerMaxDist = -1.0D;
        }
    }

    public static void endShadowBlockEntityDistance() {
        activeShadowBerMaxDist = -1.0D;
    }

    /**
     * Drop-in wrapper around {@code ShadowRenderingState.renderBlockEntities} with guaranteed
     * {@code try/finally} cleanup of the active entity shadow distance window.
     */
    public static int renderShadowBlockEntities(
            Object shadowRenderer,
            Object bufferSource,
            Object poseStack,
            Object camera,
            double camX,
            double camY,
            double camZ,
            float tickDelta,
            boolean hasEntityFrustum,
            boolean lightsOnly,
            float halfPlaneLength,
            float renderDistanceMultiplier,
            float entityShadowDistanceMultiplier) {
        beginShadowBlockEntityDistance(
                hasEntityFrustum, halfPlaneLength, renderDistanceMultiplier,
                entityShadowDistanceMultiplier, camX, camY, camZ);
        try {
            return IrisDistanceBridge.invokeRenderBlockEntities(
                    shadowRenderer, bufferSource, poseStack, camera,
                    camX, camY, camZ, tickDelta, hasEntityFrustum, lightsOnly);
        } finally {
            endShadowBlockEntityDistance();
        }
    }

    /**
     * Fast-path guard at the head of {@code BlockEntityRenderDispatcher.render(m_112267_)}.
     * Costs a single static double comparison when inactive (main pass or multiplier >= 1.0).
     */
    public static boolean shouldCullShadowBlockEntity(BlockEntity blockEntity) {
        double maxDist = activeShadowBerMaxDist;
        if (maxDist <= 0.0D || blockEntity == null) {
            return false;
        }
        return shouldCullShadowBlockEntity(blockEntity, maxDist, activeShadowCamX, activeShadowCamY, activeShadowCamZ);
    }

    /** Pure distance check exposed for unit testing (matches Iris BoxCuller with 1-block BE padding). */
    public static boolean shouldCullShadowBlockEntity(
            BlockEntity blockEntity,
            double maxDist,
            double camX,
            double camY,
            double camZ) {
        if (blockEntity == null || !(maxDist > 0.0D)) {
            return false;
        }
        BlockPos pos = blockEntity.m_58899_();
        if (pos == null) {
            return false;
        }
        double limit = maxDist + 1.0D;
        double dx = Math.abs((double) pos.m_123341_() - camX);
        double dy = Math.abs((double) pos.m_123342_() - camY);
        double dz = Math.abs((double) pos.m_123343_() - camZ);
        if (dx <= limit && dy <= limit && dz <= limit) {
            return false;
        }
        // Never cull global/infinite-extent block entities (beacons, large multi-block renderers).
        try {
            AABB bounds = blockEntity.getRenderBoundingBox();
            if (bounds == null || IForgeBlockEntity.INFINITE_EXTENT_AABB.equals(bounds)
                    || Double.isInfinite(bounds.f_82288_) || Double.isInfinite(bounds.f_82291_)) {
                return false;
            }
            return bounds.f_82291_ < camX - maxDist || bounds.f_82288_ > camX + maxDist
                    || bounds.f_82292_ < camY - maxDist || bounds.f_82289_ > camY + maxDist
                    || bounds.f_82293_ < camZ - maxDist || bounds.f_82290_ > camZ + maxDist;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static final class IrisDistanceBridge {
        static double userShadowDistanceBlocks() {
            int chunks = net.irisshaders.iris.gui.option.IrisVideoSettings.getOverriddenShadowDistance(
                    net.irisshaders.iris.gui.option.IrisVideoSettings.shadowDistance);
            return (double) chunks * 16.0D;
        }

        static int invokeRenderBlockEntities(
                Object shadowRenderer,
                Object bufferSource,
                Object poseStack,
                Object camera,
                double camX,
                double camY,
                double camZ,
                float tickDelta,
                boolean hasEntityFrustum,
                boolean lightsOnly) {
            return net.irisshaders.iris.shadows.ShadowRenderingState.renderBlockEntities(
                    (net.irisshaders.iris.shadows.ShadowRenderer) shadowRenderer,
                    (net.minecraft.client.renderer.MultiBufferSource.BufferSource) bufferSource,
                    (com.mojang.blaze3d.vertex.PoseStack) poseStack,
                    (net.minecraft.client.Camera) camera,
                    camX, camY, camZ, tickDelta, hasEntityFrustum, lightsOnly);
        }
    }
}
