package io.github.stannummc.stannum.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.stannummc.stannum.compat.oculus.OculusCompat;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import io.github.stannummc.stannum.mixin.meteorshower.DefaultTrailBufferAccess;
import io.github.stannummc.stannum.mixin.meteorshower.MeteorFrustumAccess;
import it.hurts.octostudios.octolib.modules.particles.OctoRenderManager;
import it.hurts.octostudios.octolib.modules.particles.RenderProvider;
import it.hurts.octostudios.octolib.modules.particles.trail.TrailBuffer;
import it.hurts.octostudios.octolib.util.TesselatorUtils;
import net.exmo.meteor_shower.config.TrailConfigManager;
import net.exmo.meteor_shower.config.data.TrailConfigData;
import net.exmo.meteor_shower.content.entity.FallenStarEntity;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteOrder;
import java.util.Deque;
import java.util.Map;
import java.util.Queue;

/**
 * Zero-allocation, camera-LOD-restored, frustum-culled trail rendering & config-lookup optimization
 * for {@code meteor_shower} ({@code FallenStarEntity}) + {@code OctoLib} ({@code LevelRenderEvents} /
 * {@code TrailProvider}).
 *
 * <p>All optional {@code net.exmo.meteor_shower.*} and {@code it.hurts.octostudios.octolib.*} class
 * references are isolated inside dedicated nested bridge classes so this outer class loads safely
 * when either mod is absent.</p>
 */
public final class MeteorShowerTrailCompat {
    public static final String PROPERTY = "stannum.meteorShowerFastTrail";
    public static final boolean ENABLED = Boolean.parseBoolean(System.getProperty(PROPERTY, "true"));

    public static final int POSITION_COLOR_STRIDE = 16;
    private static final int MAX_DIRECT_VERTICES = 1024;
    private static final boolean NATIVE_LITTLE_ENDIAN = ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN;

    // Exact FallenStarEntity LOD thresholds (55m, 90m, 130m) + smooth far-sky tiers (260m, 520m)
    public static final double MEDIUM_QUALITY_DISTANCE_SQ = 55.0D * 55.0D;   // 3,025
    public static final double LOW_QUALITY_DISTANCE_SQ = 90.0D * 90.0D;      // 8,100
    public static final double FAR_QUALITY_DISTANCE_SQ = 130.0D * 130.0D;    // 16,900
    public static final double SKY_FAR_DISTANCE_SQ = 260.0D * 260.0D;        // 67,600
    public static final double SKY_ULTRA_FAR_DISTANCE_SQ = 520.0D * 520.0D;  // 270,400

    private static final QualityProfile PROFILE_HIGH = new QualityProfile(56, 1.0F, true, true, 1.0F);
    private static final QualityProfile PROFILE_MEDIUM = new QualityProfile(38, 0.86F, false, true, 0.92F);
    private static final QualityProfile PROFILE_LOW = new QualityProfile(24, 0.72F, false, false, 0.82F);
    private static final QualityProfile PROFILE_FAR = new QualityProfile(24, 0.55F, false, false, 0.72F);
    private static final QualityProfile PROFILE_SKY_FAR = new QualityProfile(12, 0.55F, false, false, 0.72F);
    private static final QualityProfile PROFILE_SKY_ULTRA_FAR = new QualityProfile(8, 0.55F, false, false, 0.72F);

    private static final String FALLEN_STAR = "net.exmo.meteor_shower.content.entity.FallenStarEntity";
    private static final String TRAIL_CONFIG_MANAGER = "net.exmo.meteor_shower.config.TrailConfigManager";
    private static final String TRAIL_CONFIG_DATA = "net.exmo.meteor_shower.config.data.TrailConfigData";
    private static final String OCTO_LEVEL_RENDER = "it.hurts.octostudios.octolib.event.LevelRenderEvents";
    private static final String OCTO_RENDER_MANAGER = "it.hurts.octostudios.octolib.modules.particles.OctoRenderManager";
    private static final String DEFAULT_TRAIL_BUFFER =
            "it.hurts.octostudios.octolib.modules.particles.trail.DefaultTrailBuffer";
    private static final String TESSELATOR_UTILS = "it.hurts.octostudios.octolib.util.TesselatorUtils";

    private static final boolean MODS_PRESENT =
            isResourcePresent("net/exmo/meteor_shower/content/entity/FallenStarEntity.class")
                    && isResourcePresent("it/hurts/octostudios/octolib/event/LevelRenderEvents.class");
    private static final boolean CONFIG_MANAGER_PRESENT =
            isResourcePresent("net/exmo/meteor_shower/config/TrailConfigManager.class");

    // Independent per-seam circuit breakers
    private static volatile boolean trailRenderTripped;
    private static volatile boolean directWriteTripped;
    private static volatile boolean distanceLodTripped;
    private static volatile boolean particleSkipTripped;

    // 0 = dirty/uncomputed, 1 = skip particle trail lookup (no particle keys configured), -1 = do not skip
    private static volatile int particleSkipState;

    private static final TrailScratch RENDER_SCRATCH = new TrailScratch();
    private static final ThreadLocal<TrailScratch> WORKER_SCRATCH = ThreadLocal.withInitial(TrailScratch::new);

    private MeteorShowerTrailCompat() {}

    public static final class QualityProfile {
        public final int maxPoints;
        public final float alphaScale;
        public final boolean crossRibbon;
        public final boolean drawHeadFlare;
        public final float widthScale;

        QualityProfile(int maxPoints, float alphaScale, boolean crossRibbon,
                       boolean drawHeadFlare, float widthScale) {
            this.maxPoints = maxPoints;
            this.alphaScale = alphaScale;
            this.crossRibbon = crossRibbon;
            this.drawHeadFlare = drawHeadFlare;
            this.widthScale = widthScale;
        }
    }

    static final class TrailScratch {
        double[] rawX = new double[128];
        double[] rawY = new double[128];
        double[] rawZ = new double[128];
        double[] interpX = new double[128];
        double[] interpY = new double[128];
        double[] interpZ = new double[128];
        double[] sampledX = new double[128];
        double[] sampledY = new double[128];
        double[] sampledZ = new double[128];
        final Matrix4f matrix = new Matrix4f();
        final Vector4f vec4 = new Vector4f();
        VertexConsumer cachedConsumer;
        ShaderEntityBufferAccess cachedDirectTarget;
        boolean inUse;

        void clearCachedConsumer() {
            cachedConsumer = null;
            cachedDirectTarget = null;
        }

        void ensureCapacity(int minCapacity) {
            if (minCapacity <= rawX.length) {
                return;
            }
            int next = Math.max(minCapacity, rawX.length << 1);
            rawX = new double[next];
            rawY = new double[next];
            rawZ = new double[next];
            interpX = new double[next];
            interpY = new double[next];
            interpZ = new double[next];
            sampledX = new double[next];
            sampledY = new double[next];
            sampledZ = new double[next];
        }
    }

    private static boolean isResourcePresent(String resourcePath) {
        ClassLoader cl = MeteorShowerTrailCompat.class.getClassLoader();
        return cl != null && cl.getResource(resourcePath) != null;
    }

    public static boolean isTrailRenderTripped() {
        return trailRenderTripped;
    }

    public static boolean isDirectWriteTripped() {
        return directWriteTripped;
    }

    public static boolean isDistanceLodTripped() {
        return distanceLodTripped;
    }

    public static boolean isParticleSkipTripped() {
        return particleSkipTripped;
    }

    public static void tripTrailRender(String target, Throwable failure) {
        trailRenderTripped = true;
        if (failure != null) {
            OptimizationWarnings.fallback("meteorShowerFastTrail", target, failure);
        }
    }

    public static void tripDirectWrite(String target, Throwable failure) {
        directWriteTripped = true;
        if (failure != null) {
            OptimizationWarnings.fallback("meteorShowerDirectBuffer", target, failure);
        }
    }

    public static void tripDistanceLod(String target, Throwable failure) {
        distanceLodTripped = true;
        if (failure != null) {
            OptimizationWarnings.fallback("meteorShowerDistanceLod", target, failure);
        }
    }

    public static void tripParticleSkip(String target, Throwable failure) {
        particleSkipTripped = true;
        particleSkipState = -1;
        if (failure != null) {
            OptimizationWarnings.fallback("meteorShowerParticleTrailSkip", target, failure);
        }
    }

    public static void invalidateTrailConfigCache() {
        particleSkipState = 0;
    }

    /**
     * Bytecode contract check for {@code FallenStarEntity} + {@code OctoLib} trail hooks.
     */
    public static boolean matchesTrailContracts(BytecodeProbe probe) {
        if (probe == null) {
            return false;
        }
        return probe.hasMethod(FALLEN_STAR, "getViewerDistanceSq", "()D")
                && probe.hasMethod(FALLEN_STAR, "getTrailMaxLength", "()I")
                && probe.hasMethod(FALLEN_STAR, "getTrailUpdateFrequency", "()I")
                && probe.hasMethod(FALLEN_STAR, "getTrailScale", "()D")
                && probe.hasMethod(FALLEN_STAR, "getTrailInterpolationPoints", "()I")
                && probe.hasMethod(FALLEN_STAR, "getTrailFadeInColor", "()I")
                && probe.hasMethod(FALLEN_STAR, "getTrailFadeOutColor", "()I")
                && probe.hasMethod(FALLEN_STAR, "isTrailAlive", "()Z")
                && probe.hasMethod(FALLEN_STAR, "getTrailPosition", "(F)Lnet/minecraft/world/phys/Vec3;")
                && probe.hasMethod(OCTO_LEVEL_RENDER, "onRenderLevelStage",
                        "(Lnet/minecraftforge/client/event/RenderLevelStageEvent;)V")
                && probe.hasMethod(OCTO_RENDER_MANAGER, "getProviders", "()Ljava/util/Queue;")
                && probe.hasMethod(OCTO_RENDER_MANAGER, "getOrCreateBuffer",
                        "(Lit/hurts/octostudios/octolib/modules/particles/RenderProvider;)"
                                + "Lit/hurts/octostudios/octolib/modules/particles/RenderBuffer;")
                && probe.hasField(DEFAULT_TRAIL_BUFFER, "points", "Ljava/util/Deque;")
                && probe.hasField(TESSELATOR_UTILS, "TRAIL_RENDER_TYPE",
                        "Lnet/minecraft/client/renderer/RenderType;");
    }

    /**
     * Bytecode contract check for invalidating the cached particle lookup decision.
     */
    public static boolean matchesConfigManagerContract(BytecodeProbe probe) {
        if (probe == null) {
            return false;
        }
        return probe.hasMethod(TRAIL_CONFIG_MANAGER, "loadConfigs", "()V")
                && probe.hasMethod(TRAIL_CONFIG_MANAGER, "loadDefaultConfigs", "()V")
                && probe.hasMethod(TRAIL_CONFIG_MANAGER, "getEntityTrails", "()Ljava/util/Map;")
                && probe.hasMethod(TRAIL_CONFIG_MANAGER, "getParticleTrails", "()Ljava/util/Map;")
                && probe.hasMethod(TRAIL_CONFIG_MANAGER, "setEntityTrail",
                        "(Ljava/lang/String;L" + TRAIL_CONFIG_DATA.replace('.', '/') + ";)V");
    }

    /**
     * Computes squared distance from the live main camera to {@code entity}, fixing
     * {@code FallenStarEntity.getViewerDistanceSq()}'s broken 64m {@code getNearestPlayer} lookup.
     * Returns {@code -1.0D} when disabled, tripped, or camera is unavailable.
     */
    public static double tryComputeCameraDistanceSq(Entity entity) {
        if (!ENABLED || distanceLodTripped || entity == null) {
            return -1.0D;
        }
        try {
            Minecraft mc = Minecraft.m_91087_();
            if (mc == null) {
                return -1.0D;
            }
            GameRenderer gameRenderer = mc.f_91063_;
            if (gameRenderer != null) {
                Camera camera = gameRenderer.m_109153_();
                if (camera != null) {
                    Vec3 camPos = camera.m_90583_();
                    if (camPos != null) {
                        return computeDistanceSq(
                                entity.m_20185_(), entity.m_20186_(), entity.m_20189_(),
                                camPos.f_82479_, camPos.f_82480_, camPos.f_82481_);
                    }
                }
            }
            if (mc.f_91074_ != null) {
                return computeDistanceSq(
                        entity.m_20185_(), entity.m_20186_(), entity.m_20189_(),
                        mc.f_91074_.m_20185_(), mc.f_91074_.m_20186_(), mc.f_91074_.m_20189_());
            }
            return -1.0D;
        } catch (Throwable failure) {
            tripDistanceLod("FallenStarEntity.getViewerDistanceSq", failure);
            return -1.0D;
        }
    }

    /**
     * Entrypoint invoked from {@code OctoLevelRenderEventsMixin} at HEAD of
     * {@code LevelRenderEvents.onRenderLevelStage}. Returns {@code true} only when this hook
     * handled the full stage cleanly; returns {@code false} to let upstream run untouched.
     */
    public static boolean tryRenderLevelStage(RenderLevelStageEvent event) {
        if (!ENABLED || trailRenderTripped || !MODS_PRESENT || event == null) {
            return false;
        }
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            return false;
        }
        try {
            return TrailBridge.tryRenderLevelStage(event);
        } catch (Throwable failure) {
            tripTrailRender("LevelRenderEvents.onRenderLevelStage", failure);
            return false;
        }
    }

    /**
     * Fast check invoked by {@code MeteorParticleTrailPatcher} at the head of {@code meteor_shower}'s
     * {@code ParticleEngineMixin.createParticle} handler. Returns {@code true} when neither
     * {@code entityTrails} nor {@code particleTrails} contains any registered particle type ID.
     */
    public static boolean shouldSkipParticleTrailLookup() {
        if (!ENABLED || particleSkipTripped || !CONFIG_MANAGER_PRESENT) {
            return false;
        }
        int state = particleSkipState;
        if (state != 0) {
            return state > 0;
        }
        try {
            boolean skip = ParticleTrailBridge.canSkipParticleLookup();
            particleSkipState = skip ? 1 : -1;
            return skip;
        } catch (Throwable failure) {
            tripParticleSkip("ParticleEngineMixin.createParticle", failure);
            return false;
        }
    }

    // ---- Pure-math & geometry helpers (package-public for exhaustive offline parity testing) ----

    public static double computeDistanceSq(double ax, double ay, double az,
                                           double bx, double by, double bz) {
        double dx = ax - bx;
        double dy = ay - by;
        double dz = az - bz;
        return dx * dx + dy * dy + dz * dz;
    }

    public static QualityProfile resolveQualityProfile(double distanceSq) {
        if (distanceSq > SKY_ULTRA_FAR_DISTANCE_SQ) {
            return PROFILE_SKY_ULTRA_FAR;
        }
        if (distanceSq > SKY_FAR_DISTANCE_SQ) {
            return PROFILE_SKY_FAR;
        }
        if (distanceSq > FAR_QUALITY_DISTANCE_SQ) {
            return PROFILE_FAR;
        }
        if (distanceSq > LOW_QUALITY_DISTANCE_SQ) {
            return PROFILE_LOW;
        }
        if (distanceSq > MEDIUM_QUALITY_DISTANCE_SQ) {
            return PROFILE_MEDIUM;
        }
        return PROFILE_HIGH;
    }

    /**
     * Exact zero-allocation replica of {@code TrailProvider.getTrailRenderPositions(List, float)}.
     */
    public static int interpolateTrailPositions(double[] rawX, double[] rawY, double[] rawZ, int rawCount,
                                                float partialTick,
                                                double[] outX, double[] outY, double[] outZ) {
        if (rawCount < 3) {
            for (int i = 0; i < rawCount; i++) {
                outX[i] = rawX[i];
                outY[i] = rawY[i];
                outZ[i] = rawZ[i];
            }
            return rawCount;
        }
        outX[0] = rawX[0];
        outY[0] = rawY[0];
        outZ[0] = rawZ[0];
        double delta = partialTick;
        int limit = rawCount - 2;
        int count = 1;
        for (int i = 1; i < limit; i++) {
            double fromX = rawX[i + 1];
            double fromY = rawY[i + 1];
            double fromZ = rawZ[i + 1];
            outX[count] = fromX + delta * (rawX[i] - fromX);
            outY[count] = fromY + delta * (rawY[i] - fromY);
            outZ[count] = fromZ + delta * (rawZ[i] - fromZ);
            count++;
        }
        return count;
    }

    /**
     * Exact zero-allocation replica of {@code FallenStarEntity.sampleTrailPoints(List, int)}.
     */
    public static int sampleTrailPoints(double[] srcX, double[] srcY, double[] srcZ, int size, int maxPoints,
                                        double[] outX, double[] outY, double[] outZ) {
        if (size <= maxPoints || maxPoints <= 2) {
            for (int i = 0; i < size; i++) {
                outX[i] = srcX[i];
                outY[i] = srcY[i];
                outZ[i] = srcZ[i];
            }
            return size;
        }
        int step = Math.max(1, (size - 1) / (maxPoints - 1));
        if (step <= 1) {
            for (int i = 0; i < size; i++) {
                outX[i] = srcX[i];
                outY[i] = srcY[i];
                outZ[i] = srcZ[i];
            }
            return size;
        }
        int count = 0;
        int lastSampled = -1;
        for (int i = 0; i < size; i += step) {
            outX[count] = srcX[i];
            outY[count] = srcY[i];
            outZ[count] = srcZ[i];
            count++;
            lastSampled = i;
        }
        int lastIdx = size - 1;
        if (count == 0 || lastSampled != lastIdx) {
            outX[count] = srcX[lastIdx];
            outY[count] = srcY[lastIdx];
            outZ[count] = srcZ[lastIdx];
            count++;
        }
        return count;
    }

    public static boolean isBoxVisible(Frustum frustum,
                                       double minX, double minY, double minZ,
                                       double maxX, double maxY, double maxZ) {
        if (frustum == null) {
            return true;
        }
        if (frustum.getClass() == Frustum.class && frustum instanceof MeteorFrustumAccess access) {
            return access.stannum$cubeInFrustum(minX, minY, minZ, maxX, maxY, maxZ);
        }
        return frustum.m_113029_(new AABB(minX, minY, minZ, maxX, maxY, maxZ));
    }

    public static float clamp01(float value) {
        return Math.max(0.0F, Math.min(1.0F, value));
    }

    public static float computeTrailWidth(float baseWidth, float progress) {
        float clamped = clamp01(progress);
        float inv = 1.0F - clamped;
        return baseWidth * (0.18F + 1.24F * inv * inv);
    }

    public static int scaleAlpha(int argb, float scale) {
        int alpha = (argb >>> 24) & 0xFF;
        int scaledAlpha = (int) (alpha * clamp01(scale));
        return ((scaledAlpha & 0xFF) << 24) | (argb & 0x00FFFFFF);
    }

    public static int lerpArgb(int from, int to, float t) {
        float clamped = clamp01(t);
        int a0 = (from >>> 24) & 0xFF;
        int r0 = (from >>> 16) & 0xFF;
        int g0 = (from >>> 8) & 0xFF;
        int b0 = from & 0xFF;

        int a1 = (to >>> 24) & 0xFF;
        int r1 = (to >>> 16) & 0xFF;
        int g1 = (to >>> 8) & 0xFF;
        int b1 = to & 0xFF;

        int a = (int) (a0 + (a1 - a0) * clamped);
        int r = (int) (r0 + (r1 - r0) * clamped);
        int g = (int) (g0 + (g1 - g0) * clamped);
        int b = (int) (b0 + (b1 - b0) * clamped);
        return ((a & 0xFF) << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
    }

    public static int argbToAbgr(int argb) {
        return (argb & 0xFF00FF00) | ((argb & 0x00FF0000) >>> 16) | ((argb & 0x000000FF) << 16);
    }

    /**
     * Resolves an unextended 16B {@code POSITION_COLOR} direct target when safe; returns {@code null}
     * on Iris-extended buffers, wrapped consumers, non-little-endian hosts, or tripped direct writer.
     */
    static ShaderEntityBufferAccess resolvePositionColorTarget(VertexConsumer consumer) {
        if (!NATIVE_LITTLE_ENDIAN || directWriteTripped || consumer == null) {
            return null;
        }
        try {
            BufferBuilder builder = OculusCompat.unwrapCleanBufferBuilder(consumer);
            if (builder == null || !(builder instanceof ShaderEntityBufferAccess access)) {
                return null;
            }
            if (OculusCompat.isExtendedBufferBuilder(builder)) {
                return null;
            }
            return access;
        } catch (Throwable failure) {
            tripDirectWrite("MeteorShowerTrailCompat.resolvePositionColorTarget", failure);
            return null;
        }
    }

    /**
     * Emits all ribbon quads and optional head flare for a sampled meteor trail using either
     * bulk-reserved 16B off-heap writes (when {@code directTarget} accepts unextended
     * {@code POSITION_COLOR} {@code QUADS}) or zero-allocation scalar {@code VertexConsumer} calls.
     */
    public static void emitTrailGeometry(VertexConsumer consumer,
                                         ShaderEntityBufferAccess directTarget,
                                         Matrix4f matrix,
                                         double[] xs, double[] ys, double[] zs, int count,
                                         QualityProfile profile,
                                         int cachedFadeInColor, int cachedFadeOutColor,
                                         float baseWidth,
                                         double motionX, double motionY, double motionZ,
                                         Vector4f scratchVec) {
        if (count < 2) {
            return;
        }
        int segmentCount = count - 1;
        int startColor = scaleAlpha(cachedFadeInColor, profile.alphaScale);
        int endColor = scaleAlpha(cachedFadeOutColor, profile.alphaScale);
        int maxQuads = segmentCount * (profile.crossRibbon ? 2 : 1) + (profile.drawHeadFlare ? 2 : 0);
        int maxVerts = maxQuads << 2;

        if (directTarget != null && !directWriteTripped && maxVerts > 0 && maxVerts <= MAX_DIRECT_VERTICES) {
            try {
                long baseAddr = directTarget.stannum$reserveQuads(
                        DefaultVertexFormat.f_85815_, POSITION_COLOR_STRIDE, maxVerts);
                if (baseAddr != 0L) {
                    int writtenVerts = emitTrailDirect(baseAddr, matrix, xs, ys, zs, count,
                            profile, startColor, endColor, cachedFadeInColor, baseWidth,
                            motionX, motionY, motionZ, scratchVec);
                    if (writtenVerts > 0) {
                        directTarget.stannum$commitQuads(POSITION_COLOR_STRIDE, writtenVerts);
                    }
                    return;
                }
            } catch (Throwable failure) {
                tripDirectWrite("MeteorShowerTrailCompat.emitTrailDirect", failure);
            }
        }

        emitTrailConsumer(consumer, matrix, xs, ys, zs, count,
                profile, startColor, endColor, cachedFadeInColor, baseWidth,
                motionX, motionY, motionZ, scratchVec);
    }

    private static int emitTrailDirect(long addr, Matrix4f matrix,
                                       double[] xs, double[] ys, double[] zs, int count,
                                       QualityProfile profile,
                                       int startColor, int endColor, int cachedFadeInColor,
                                       float baseWidth,
                                       double motionX, double motionY, double motionZ,
                                       Vector4f scratchVec) {
        long cursor = addr;
        int segmentCount = count - 1;
        boolean crossRibbon = profile.crossRibbon;

        for (int i = 0; i < segmentCount; i++) {
            double p0x = xs[i], p0y = ys[i], p0z = zs[i];
            double p1x = xs[i + 1], p1y = ys[i + 1], p1z = zs[i + 1];
            double tx = p1x - p0x, ty = p1y - p0y, tz = p1z - p0z;
            double lenSq = tx * tx + ty * ty + tz * tz;
            if (lenSq < 1.0E-8D) {
                continue;
            }
            double invLen = 1.0D / Math.sqrt(lenSq);
            tx *= invLen;
            ty *= invLen;
            tz *= invLen;

            // normal = orthogonalVector(tangent, WORLD_UP(0,1,0), WORLD_FORWARD(0,0,1))
            double nx, ny, nz;
            double nLenSq = tz * tz + tx * tx;
            if (nLenSq >= 1.0E-8D) {
                double nInv = 1.0D / Math.sqrt(nLenSq);
                nx = -tz * nInv;
                ny = 0.0D;
                nz = tx * nInv;
            } else {
                double fLenSq = ty * ty + tx * tx;
                if (fLenSq < 1.0E-8D) {
                    continue;
                }
                double fInv = 1.0D / Math.sqrt(fLenSq);
                nx = ty * fInv;
                ny = -tx * fInv;
                nz = 0.0D;
            }

            // binormal = orthogonalVector(tangent, normal, WORLD_RIGHT(1,0,0))
            double bx = ty * nz - tz * ny;
            double by = tz * nx - tx * nz;
            double bz = tx * ny - ty * nx;
            double bLenSq = bx * bx + by * by + bz * bz;
            if (bLenSq >= 1.0E-8D) {
                double bInv = 1.0D / Math.sqrt(bLenSq);
                bx *= bInv;
                by *= bInv;
                bz *= bInv;
            } else {
                double rLenSq = tz * tz + ty * ty;
                if (rLenSq < 1.0E-8D) {
                    continue;
                }
                double rInv = 1.0D / Math.sqrt(rLenSq);
                bx = 0.0D;
                by = tz * rInv;
                bz = -ty * rInv;
            }

            float progress0 = (float) i / (float) segmentCount;
            float progress1 = (float) (i + 1) / (float) segmentCount;
            float width0 = computeTrailWidth(baseWidth, progress0);
            float width1 = computeTrailWidth(baseWidth, progress1);
            int abgr0 = argbToAbgr(lerpArgb(startColor, endColor, progress0));
            int abgr1 = argbToAbgr(lerpArgb(startColor, endColor, progress1));

            cursor = writeRibbonQuadDirect(cursor, matrix, scratchVec,
                    p0x, p0y, p0z, p1x, p1y, p1z, nx, ny, nz, width0, width1, abgr0, abgr1);
            if (crossRibbon) {
                cursor = writeRibbonQuadDirect(cursor, matrix, scratchVec,
                        p0x, p0y, p0z, p1x, p1y, p1z, bx, by, bz,
                        width0 * 0.92F, width1 * 0.92F, abgr0, abgr1);
            }
        }

        if (profile.drawHeadFlare && count > 0) {
            double hx = xs[0], hy = ys[0], hz = zs[0];
            double dx = (count > 1) ? (xs[1] - hx) : motionX;
            double dy = (count > 1) ? (ys[1] - hy) : motionY;
            double dz = (count > 1) ? (zs[1] - hz) : motionZ;
            int headColor = scaleAlpha(cachedFadeInColor, Math.min(1.0F, profile.alphaScale * 1.2F));
            float radius = baseWidth * 1.3F;
            cursor = writeHeadFlareDirect(cursor, matrix, scratchVec,
                    hx, hy, hz, dx, dy, dz, motionX, motionY, motionZ, radius, headColor);
        }

        return (int) ((cursor - addr) / POSITION_COLOR_STRIDE);
    }

    private static long writeRibbonQuadDirect(long addr, Matrix4f matrix, Vector4f vec,
                                              double p0x, double p0y, double p0z,
                                              double p1x, double p1y, double p1z,
                                              double ax, double ay, double az,
                                              float width0, float width1,
                                              int abgr0, int abgr1) {
        double a0x = ax * (double) width0, a0y = ay * (double) width0, a0z = az * (double) width0;
        double a1x = ax * (double) width1, a1y = ay * (double) width1, a1z = az * (double) width1;
        addr = putVertexDirect(addr, matrix, vec, (float) (p0x + a0x), (float) (p0y + a0y), (float) (p0z + a0z), abgr0);
        addr = putVertexDirect(addr, matrix, vec, (float) (p0x - a0x), (float) (p0y - a0y), (float) (p0z - a0z), abgr0);
        addr = putVertexDirect(addr, matrix, vec, (float) (p1x - a1x), (float) (p1y - a1y), (float) (p1z - a1z), abgr1);
        addr = putVertexDirect(addr, matrix, vec, (float) (p1x + a1x), (float) (p1y + a1y), (float) (p1z + a1z), abgr1);
        return addr;
    }

    private static long writeHeadFlareDirect(long addr, Matrix4f matrix, Vector4f vec,
                                             double hx, double hy, double hz,
                                             double dx, double dy, double dz,
                                             double motionX, double motionY, double motionZ,
                                             float radius, int headColor) {
        double tx, ty, tz;
        double lenSq = dx * dx + dy * dy + dz * dz;
        if (lenSq >= 1.0E-8D) {
            double inv = 1.0D / Math.sqrt(lenSq);
            tx = dx * inv;
            ty = dy * inv;
            tz = dz * inv;
        } else {
            double mLenSq = motionX * motionX + motionY * motionY + motionZ * motionZ;
            if (mLenSq >= 1.0E-8D) {
                double inv = 1.0D / Math.sqrt(mLenSq);
                tx = motionX * inv;
                ty = motionY * inv;
                tz = motionZ * inv;
            } else {
                tx = 0.0D;
                ty = -1.0D;
                tz = 0.0D;
            }
        }

        double nx, ny, nz;
        double nLenSq = tz * tz + tx * tx;
        if (nLenSq >= 1.0E-8D) {
            double nInv = 1.0D / Math.sqrt(nLenSq);
            nx = -tz * nInv;
            ny = 0.0D;
            nz = tx * nInv;
        } else {
            double fLenSq = ty * ty + tx * tx;
            if (fLenSq < 1.0E-8D) {
                return addr;
            }
            double fInv = 1.0D / Math.sqrt(fLenSq);
            nx = ty * fInv;
            ny = -tx * fInv;
            nz = 0.0D;
        }

        double bx = ty * nz - tz * ny;
        double by = tz * nx - tx * nz;
        double bz = tx * ny - ty * nx;
        double bLenSq = bx * bx + by * by + bz * bz;
        if (bLenSq >= 1.0E-8D) {
            double bInv = 1.0D / Math.sqrt(bLenSq);
            bx *= bInv;
            by *= bInv;
            bz *= bInv;
        } else {
            double rLenSq = tz * tz + ty * ty;
            if (rLenSq < 1.0E-8D) {
                return addr;
            }
            double rInv = 1.0D / Math.sqrt(rLenSq);
            bx = 0.0D;
            by = tz * rInv;
            bz = -ty * rInv;
        }

        double sx = tx * (double) (radius * 0.55F);
        double sy = ty * (double) (radius * 0.55F);
        double sz = tz * (double) (radius * 0.55F);

        double nnx = nx * (double) radius;
        double nny = ny * (double) radius;
        double nnz = nz * (double) radius;

        double bbx = bx * (double) (radius * 0.85F);
        double bby = by * (double) (radius * 0.85F);
        double bbz = bz * (double) (radius * 0.85F);

        int abgrHead = argbToAbgr(headColor);
        addr = putVertexDirect(addr, matrix, vec, (float) ((hx + nnx) + sx), (float) ((hy + nny) + sy), (float) ((hz + nnz) + sz), abgrHead);
        addr = putVertexDirect(addr, matrix, vec, (float) ((hx - nnx) + sx), (float) ((hy - nny) + sy), (float) ((hz - nnz) + sz), abgrHead);
        addr = putVertexDirect(addr, matrix, vec, (float) ((hx - nnx) - sx), (float) ((hy - nny) - sy), (float) ((hz - nnz) - sz), abgrHead);
        addr = putVertexDirect(addr, matrix, vec, (float) ((hx + nnx) - sx), (float) ((hy + nny) - sy), (float) ((hz + nnz) - sz), abgrHead);

        int abgrSoft = argbToAbgr(scaleAlpha(headColor, 0.65F));
        addr = putVertexDirect(addr, matrix, vec, (float) ((hx + bbx) + sx), (float) ((hy + bby) + sy), (float) ((hz + bbz) + sz), abgrSoft);
        addr = putVertexDirect(addr, matrix, vec, (float) ((hx - bbx) + sx), (float) ((hy - bby) + sy), (float) ((hz - bbz) + sz), abgrSoft);
        addr = putVertexDirect(addr, matrix, vec, (float) ((hx - bbx) - sx), (float) ((hy - bby) - sy), (float) ((hz - bbz) - sz), abgrSoft);
        addr = putVertexDirect(addr, matrix, vec, (float) ((hx + bbx) - sx), (float) ((hy + bby) - sy), (float) ((hz + bbz) - sz), abgrSoft);
        return addr;
    }

    private static long putVertexDirect(long addr, Matrix4f matrix, Vector4f vec,
                                        float x, float y, float z, int abgr) {
        vec.set(x, y, z, 1.0F);
        matrix.transform(vec);
        MemoryUtil.memPutFloat(addr, vec.x());
        MemoryUtil.memPutFloat(addr + 4L, vec.y());
        MemoryUtil.memPutFloat(addr + 8L, vec.z());
        MemoryUtil.memPutInt(addr + 12L, abgr);
        return addr + POSITION_COLOR_STRIDE;
    }

    private static void emitTrailConsumer(VertexConsumer consumer, Matrix4f matrix,
                                          double[] xs, double[] ys, double[] zs, int count,
                                          QualityProfile profile,
                                          int startColor, int endColor, int cachedFadeInColor,
                                          float baseWidth,
                                          double motionX, double motionY, double motionZ,
                                          Vector4f scratchVec) {
        int segmentCount = count - 1;
        boolean crossRibbon = profile.crossRibbon;

        for (int i = 0; i < segmentCount; i++) {
            double p0x = xs[i], p0y = ys[i], p0z = zs[i];
            double p1x = xs[i + 1], p1y = ys[i + 1], p1z = zs[i + 1];
            double tx = p1x - p0x, ty = p1y - p0y, tz = p1z - p0z;
            double lenSq = tx * tx + ty * ty + tz * tz;
            if (lenSq < 1.0E-8D) {
                continue;
            }
            double invLen = 1.0D / Math.sqrt(lenSq);
            tx *= invLen;
            ty *= invLen;
            tz *= invLen;

            double nx, ny, nz;
            double nLenSq = tz * tz + tx * tx;
            if (nLenSq >= 1.0E-8D) {
                double nInv = 1.0D / Math.sqrt(nLenSq);
                nx = -tz * nInv;
                ny = 0.0D;
                nz = tx * nInv;
            } else {
                double fLenSq = ty * ty + tx * tx;
                if (fLenSq < 1.0E-8D) {
                    continue;
                }
                double fInv = 1.0D / Math.sqrt(fLenSq);
                nx = ty * fInv;
                ny = -tx * fInv;
                nz = 0.0D;
            }

            double bx = ty * nz - tz * ny;
            double by = tz * nx - tx * nz;
            double bz = tx * ny - ty * nx;
            double bLenSq = bx * bx + by * by + bz * bz;
            if (bLenSq >= 1.0E-8D) {
                double bInv = 1.0D / Math.sqrt(bLenSq);
                bx *= bInv;
                by *= bInv;
                bz *= bInv;
            } else {
                double rLenSq = tz * tz + ty * ty;
                if (rLenSq < 1.0E-8D) {
                    continue;
                }
                double rInv = 1.0D / Math.sqrt(rLenSq);
                bx = 0.0D;
                by = tz * rInv;
                bz = -ty * rInv;
            }

            float progress0 = (float) i / (float) segmentCount;
            float progress1 = (float) (i + 1) / (float) segmentCount;
            float width0 = computeTrailWidth(baseWidth, progress0);
            float width1 = computeTrailWidth(baseWidth, progress1);
            int color0 = lerpArgb(startColor, endColor, progress0);
            int color1 = lerpArgb(startColor, endColor, progress1);

            writeRibbonQuadConsumer(consumer, matrix, scratchVec,
                    p0x, p0y, p0z, p1x, p1y, p1z, nx, ny, nz, width0, width1, color0, color1);
            if (crossRibbon) {
                writeRibbonQuadConsumer(consumer, matrix, scratchVec,
                        p0x, p0y, p0z, p1x, p1y, p1z, bx, by, bz,
                        width0 * 0.92F, width1 * 0.92F, color0, color1);
            }
        }

        if (profile.drawHeadFlare && count > 0) {
            double hx = xs[0], hy = ys[0], hz = zs[0];
            double dx = (count > 1) ? (xs[1] - hx) : motionX;
            double dy = (count > 1) ? (ys[1] - hy) : motionY;
            double dz = (count > 1) ? (zs[1] - hz) : motionZ;
            int headColor = scaleAlpha(cachedFadeInColor, Math.min(1.0F, profile.alphaScale * 1.2F));
            float radius = baseWidth * 1.3F;
            writeHeadFlareConsumer(consumer, matrix, scratchVec,
                    hx, hy, hz, dx, dy, dz, motionX, motionY, motionZ, radius, headColor);
        }
    }

    private static void writeRibbonQuadConsumer(VertexConsumer consumer, Matrix4f matrix, Vector4f vec,
                                                double p0x, double p0y, double p0z,
                                                double p1x, double p1y, double p1z,
                                                double ax, double ay, double az,
                                                float width0, float width1,
                                                int argb0, int argb1) {
        double a0x = ax * (double) width0, a0y = ay * (double) width0, a0z = az * (double) width0;
        double a1x = ax * (double) width1, a1y = ay * (double) width1, a1z = az * (double) width1;
        putVertexConsumer(consumer, matrix, vec, (float) (p0x + a0x), (float) (p0y + a0y), (float) (p0z + a0z), argb0);
        putVertexConsumer(consumer, matrix, vec, (float) (p0x - a0x), (float) (p0y - a0y), (float) (p0z - a0z), argb0);
        putVertexConsumer(consumer, matrix, vec, (float) (p1x - a1x), (float) (p1y - a1y), (float) (p1z - a1z), argb1);
        putVertexConsumer(consumer, matrix, vec, (float) (p1x + a1x), (float) (p1y + a1y), (float) (p1z + a1z), argb1);
    }

    private static void writeHeadFlareConsumer(VertexConsumer consumer, Matrix4f matrix, Vector4f vec,
                                               double hx, double hy, double hz,
                                               double dx, double dy, double dz,
                                               double motionX, double motionY, double motionZ,
                                               float radius, int headColor) {
        double tx, ty, tz;
        double lenSq = dx * dx + dy * dy + dz * dz;
        if (lenSq >= 1.0E-8D) {
            double inv = 1.0D / Math.sqrt(lenSq);
            tx = dx * inv;
            ty = dy * inv;
            tz = dz * inv;
        } else {
            double mLenSq = motionX * motionX + motionY * motionY + motionZ * motionZ;
            if (mLenSq >= 1.0E-8D) {
                double inv = 1.0D / Math.sqrt(mLenSq);
                tx = motionX * inv;
                ty = motionY * inv;
                tz = motionZ * inv;
            } else {
                tx = 0.0D;
                ty = -1.0D;
                tz = 0.0D;
            }
        }

        double nx, ny, nz;
        double nLenSq = tz * tz + tx * tx;
        if (nLenSq >= 1.0E-8D) {
            double nInv = 1.0D / Math.sqrt(nLenSq);
            nx = -tz * nInv;
            ny = 0.0D;
            nz = tx * nInv;
        } else {
            double fLenSq = ty * ty + tx * tx;
            if (fLenSq < 1.0E-8D) {
                return;
            }
            double fInv = 1.0D / Math.sqrt(fLenSq);
            nx = ty * fInv;
            ny = -tx * fInv;
            nz = 0.0D;
        }

        double bx = ty * nz - tz * ny;
        double by = tz * nx - tx * nz;
        double bz = tx * ny - ty * nx;
        double bLenSq = bx * bx + by * by + bz * bz;
        if (bLenSq >= 1.0E-8D) {
            double bInv = 1.0D / Math.sqrt(bLenSq);
            bx *= bInv;
            by *= bInv;
            bz *= bInv;
        } else {
            double rLenSq = tz * tz + ty * ty;
            if (rLenSq < 1.0E-8D) {
                return;
            }
            double rInv = 1.0D / Math.sqrt(rLenSq);
            bx = 0.0D;
            by = tz * rInv;
            bz = -ty * rInv;
        }

        double sx = tx * (double) (radius * 0.55F);
        double sy = ty * (double) (radius * 0.55F);
        double sz = tz * (double) (radius * 0.55F);

        double nnx = nx * (double) radius;
        double nny = ny * (double) radius;
        double nnz = nz * (double) radius;

        double bbx = bx * (double) (radius * 0.85F);
        double bby = by * (double) (radius * 0.85F);
        double bbz = bz * (double) (radius * 0.85F);

        putVertexConsumer(consumer, matrix, vec, (float) ((hx + nnx) + sx), (float) ((hy + nny) + sy), (float) ((hz + nnz) + sz), headColor);
        putVertexConsumer(consumer, matrix, vec, (float) ((hx - nnx) + sx), (float) ((hy - nny) + sy), (float) ((hz - nnz) + sz), headColor);
        putVertexConsumer(consumer, matrix, vec, (float) ((hx - nnx) - sx), (float) ((hy - nny) - sy), (float) ((hz - nnz) - sz), headColor);
        putVertexConsumer(consumer, matrix, vec, (float) ((hx + nnx) - sx), (float) ((hy + nny) - sy), (float) ((hz + nnz) - sz), headColor);

        int softColor = scaleAlpha(headColor, 0.65F);
        putVertexConsumer(consumer, matrix, vec, (float) ((hx + bbx) + sx), (float) ((hy + bby) + sy), (float) ((hz + bbz) + sz), softColor);
        putVertexConsumer(consumer, matrix, vec, (float) ((hx - bbx) + sx), (float) ((hy - bby) + sy), (float) ((hz - bbz) + sz), softColor);
        putVertexConsumer(consumer, matrix, vec, (float) ((hx - bbx) - sx), (float) ((hy - bby) - sy), (float) ((hz - bbz) - sz), softColor);
        putVertexConsumer(consumer, matrix, vec, (float) ((hx + bbx) - sx), (float) ((hy + bby) - sy), (float) ((hz + bbz) - sz), softColor);
    }

    private static void putVertexConsumer(VertexConsumer consumer, Matrix4f matrix, Vector4f vec,
                                          float x, float y, float z, int argb) {
        vec.set(x, y, z, 1.0F);
        matrix.transform(vec);
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        consumer.m_5483_(vec.x(), vec.y(), vec.z()).m_6122_(r, g, b, a).m_5752_();
    }

    private static TrailScratch acquireScratch() {
        TrailScratch scratch = RenderSystem.isOnRenderThread() ? RENDER_SCRATCH : WORKER_SCRATCH.get();
        if (scratch.inUse) {
            scratch = new TrailScratch();
        }
        scratch.inUse = true;
        return scratch;
    }

    /** Isolated bridge for {@code OctoLib} + {@code FallenStarEntity} runtime rendering. */
    private static final class TrailBridge {
        private static boolean tryRenderLevelStage(RenderLevelStageEvent event) {
            Queue<RenderProvider<?, ?>> providers = OctoRenderManager.getProviders();
            if (providers == null || providers.isEmpty()) {
                return false;
            }
            boolean hasFallenStar = false;
            for (RenderProvider<?, ?> provider : providers) {
                if (provider instanceof FallenStarEntity) {
                    hasFallenStar = true;
                    break;
                }
            }
            if (!hasFallenStar) {
                return false;
            }

            Minecraft mc = Minecraft.m_91087_();
            if (mc == null) {
                return false;
            }
            ClientLevel level = mc.f_91073_;
            Vec3 camPos = event.getCamera().m_90583_();
            double camX = camPos.f_82479_;
            double camY = camPos.f_82480_;
            double camZ = camPos.f_82481_;
            Frustum frustum = event.getFrustum();
            PoseStack poseStack = event.getPoseStack();
            float partialTick = event.getPartialTick();
            MultiBufferSource.BufferSource bufferSource = mc.m_91269_().m_110104_();
            Matrix4f baseMatrix = poseStack.m_85850_().m_252922_();

            TrailScratch scratch = acquireScratch();
            scratch.clearCachedConsumer();
            try {
                for (RenderProvider<?, ?> provider : providers) {
                    if (provider instanceof FallenStarEntity star && !trailRenderTripped && level != null) {
                        boolean handled = false;
                        try {
                            handled = renderFallenStarFast(star, partialTick, baseMatrix, bufferSource,
                                    frustum, camX, camY, camZ, scratch);
                        } catch (Throwable failure) {
                            tripTrailRender("MeteorShowerTrailCompat.renderFallenStarFast", failure);
                        }
                        if (handled) {
                            continue;
                        }
                    }
                    scratch.clearCachedConsumer();
                    Vec3 pos = provider.getRenderPosition(partialTick);
                    poseStack.m_85836_();
                    poseStack.m_85837_(pos.f_82479_ - camX, pos.f_82480_ - camY, pos.f_82481_ - camZ);
                    provider.render(partialTick, poseStack, bufferSource);
                    poseStack.m_85849_();
                }
            } finally {
                scratch.clearCachedConsumer();
                scratch.inUse = false;
            }
            bufferSource.m_109911_();
            return true;
        }

        private static boolean renderFallenStarFast(FallenStarEntity star, float partialTick,
                                                    Matrix4f baseMatrix,
                                                    MultiBufferSource bufferSource,
                                                    Frustum frustum, double camX, double camY, double camZ,
                                                    TrailScratch scratch) {
            int maxLength = star.getTrailMaxLength();
            int updateFrequency = star.getTrailUpdateFrequency();
            if (maxLength <= 0 || updateFrequency <= 0) {
                return true;
            }
            if (star.getTrailInterpolationPoints() != 0) {
                return false;
            }
            // Use the same player-relative origin as the upstream renderer and OctoLib's history.
            Vec3 origin = star.getTrailPosition(partialTick);
            double rx = origin.f_82479_;
            double ry = origin.f_82480_;
            double rz = origin.f_82481_;
            double ex = star.m_20185_();
            double ey = star.m_20186_();
            double ez = star.m_20189_();
            Vec3 motion = star.m_20184_();
            double mx = motion != null ? motion.f_82479_ : 0.0D;
            double my = motion != null ? motion.f_82480_ : 0.0D;
            double mz = motion != null ? motion.f_82481_ : 0.0D;

            TrailBuffer buffer = OctoRenderManager.getOrCreateBuffer(star);
            boolean alive = star.isTrailAlive();
            int bufSize = buffer != null ? buffer.size() : 0;
            int expectedRaw = (alive ? 1 : 0) + bufSize;
            if (expectedRaw < 2) {
                return true;
            }
            scratch.ensureCapacity(expectedRaw);

            int rawCount = 0;
            double minX = rx, minY = ry, minZ = rz;
            double maxX = rx, maxY = ry, maxZ = rz;
            if (alive) {
                scratch.rawX[0] = 0.0D;
                scratch.rawY[0] = 0.0D;
                scratch.rawZ[0] = 0.0D;
                rawCount = 1;
            }
            if (buffer != null && bufSize > 0) {
                Iterable<Vec3> source = buffer;
                if (buffer instanceof DefaultTrailBufferAccess access) {
                    Deque<Vec3> deque = access.stannum$points();
                    if (deque != null) {
                        source = deque;
                    }
                }
                for (Vec3 pt : source) {
                    if (pt == null) {
                        continue;
                    }
                    double px = pt.f_82479_;
                    double py = pt.f_82480_;
                    double pz = pt.f_82481_;
                    if (rawCount == 0) {
                        minX = maxX = px;
                        minY = maxY = py;
                        minZ = maxZ = pz;
                    } else {
                        if (px < minX) minX = px;
                        if (px > maxX) maxX = px;
                        if (py < minY) minY = py;
                        if (py > maxY) maxY = py;
                        if (pz < minZ) minZ = pz;
                        if (pz > maxZ) maxZ = pz;
                    }
                    if (rawCount >= scratch.rawX.length) {
                        scratch.ensureCapacity(rawCount + 16);
                    }
                    scratch.rawX[rawCount] = px - rx;
                    scratch.rawY[rawCount] = py - ry;
                    scratch.rawZ[rawCount] = pz - rz;
                    rawCount++;
                }
            }
            if (rawCount < 2) {
                return true;
            }

            double trailScale = star.getTrailScale();
            double margin = Math.max(2.0D, trailScale * 2.5D);
            if (!isBoxVisible(frustum, minX - margin, minY - margin, minZ - margin,
                    maxX + margin, maxY + margin, maxZ + margin)) {
                return true;
            }

            int interpCount = interpolateTrailPositions(
                    scratch.rawX, scratch.rawY, scratch.rawZ, rawCount, partialTick,
                    scratch.interpX, scratch.interpY, scratch.interpZ);
            if (interpCount < 2) {
                return true;
            }

            double distSq = computeDistanceSq(ex, ey, ez, camX, camY, camZ);
            QualityProfile profile = resolveQualityProfile(distSq);
            int sampledCount = sampleTrailPoints(
                    scratch.interpX, scratch.interpY, scratch.interpZ, interpCount, profile.maxPoints,
                    scratch.sampledX, scratch.sampledY, scratch.sampledZ);
            if (sampledCount < 2) {
                return true;
            }

            if (scratch.cachedConsumer == null) {
                scratch.cachedConsumer = bufferSource.m_6299_(TesselatorUtils.TRAIL_RENDER_TYPE);
                scratch.cachedDirectTarget = resolvePositionColorTarget(scratch.cachedConsumer);
            }
            Matrix4f matrix = scratch.matrix.set(baseMatrix).translate(
                    (float) (rx - camX), (float) (ry - camY), (float) (rz - camZ));
            float baseWidth = (float) (trailScale * (double) profile.widthScale);
            emitTrailGeometry(scratch.cachedConsumer, scratch.cachedDirectTarget, matrix,
                    scratch.sampledX, scratch.sampledY, scratch.sampledZ, sampledCount,
                    profile, star.getTrailFadeInColor(), star.getTrailFadeOutColor(),
                    baseWidth, mx, my, mz, scratch.vec4);
            return true;
        }
    }

    /** Isolated bridge for {@code TrailConfigManager} particle trail lookup short-circuiting. */
    private static final class ParticleTrailBridge {
        private static boolean canSkipParticleLookup() {
            return hasNoParticleKey(TrailConfigManager.getEntityTrails())
                    && hasNoParticleKey(TrailConfigManager.getParticleTrails());
        }

        private static boolean hasNoParticleKey(Map<String, TrailConfigData> map) {
            if (map == null || map.isEmpty()) {
                return true;
            }
            for (String key : map.keySet()) {
                if (key == null) {
                    continue;
                }
                ResourceLocation id = ResourceLocation.m_135820_(key);
                if (id == null || BuiltInRegistries.f_257034_.m_7804_(id)) {
                    return false;
                }
            }
            return true;
        }
    }
}
