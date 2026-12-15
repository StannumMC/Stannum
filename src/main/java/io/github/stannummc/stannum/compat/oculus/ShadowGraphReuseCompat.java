package io.github.stannummc.stannum.compat.oculus;

import io.github.stannummc.stannum.compat.OptimizationWarnings;

import me.jellysquid.mods.sodium.client.render.chunk.ChunkUpdateType;
import me.jellysquid.mods.sodium.client.render.chunk.RenderSection;
import me.jellysquid.mods.sodium.client.render.chunk.lists.ChunkRenderList;
import me.jellysquid.mods.sodium.client.render.chunk.lists.SortedRenderLists;
import me.jellysquid.mods.sodium.client.render.viewport.CameraTransform;
import me.jellysquid.mods.sodium.client.render.viewport.Viewport;
import net.irisshaders.iris.gui.option.IrisVideoSettings;
import net.irisshaders.iris.shadows.ShadowRenderer;
import net.irisshaders.iris.shadows.frustum.BoxCuller;
import net.irisshaders.iris.shadows.frustum.CullEverythingFrustum;
import net.irisshaders.iris.shadows.frustum.advanced.AdvancedShadowCullingFrustum;
import net.irisshaders.iris.shadows.frustum.advanced.ReversedAdvancedShadowCullingFrustum;
import net.irisshaders.iris.shadows.frustum.fallback.BoxCullingFrustum;
import net.irisshaders.iris.shadows.frustum.fallback.NonCullingFrustum;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.SectionPos;
import org.embeddedt.embeddium.util.sodium.FlawlessFrames;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.ArrayDeque;
import java.util.Map;

/**
 * Runtime coordinator for safe Oculus/Mekalus + Embeddium shadow chunk graph reuse and
 * flat-packed {@code AdvancedShadowCullingFrustum} AABB culling.
 *
 * <p>Key safety invariants:
 * <ul>
 *   <li>Each {@code RenderRegion} keeps a dedicated shadow {@link ChunkRenderList} so the main
 *       terrain pass never overwrites cached shadow section lists and vice versa.</li>
 *   <li>Shadow graph reuse invalidates immediately on chunk add/remove/rebuild/upload/destroy,
 *       world or render/shadow distance changes, shader/frustum changes, FOV/projection changes,
 *       pending terrain rebuilds, camera section crossings, movement/rotation exceeding the
 *       conservative sub-padding margin (strictly inside Embeddium's {@code 1.125}-block section
 *       padding), sun-direction drift, or reaching the periodic safety refresh cap.</li>
 *   <li>All optional Iris/Oculus classes are isolated inside {@link IrisBridge} so this class
 *       loads safely when Oculus/Mekalus is absent.</li>
 * </ul>
 */
public final class ShadowGraphReuseCompat {
    public static final String REUSE_PROPERTY = "stannum.shadowGraphReuse";
    public static final String FLAT_FRUSTUM_PROPERTY = "stannum.shadowFrustumFlat";
    public static final String MAX_REUSE_FRAMES_PROPERTY = "stannum.shadowGraphReuseMaxFrames";

    private static final boolean REUSE_ENABLED =
            Boolean.parseBoolean(System.getProperty(REUSE_PROPERTY, "true"));
    private static final boolean FLAT_FRUSTUM_ENABLED =
            Boolean.parseBoolean(System.getProperty(FLAT_FRUSTUM_PROPERTY, "true"));
    private static final int MAX_CONSECUTIVE_REUSES = parseMaxReuses();

    // Keep the original displacement budget within Embeddium's frustum padding.
    static final double MAX_POS_DELTA = 0.35D;
    static final double MAX_POS_DELTA_SQ = MAX_POS_DELTA * MAX_POS_DELTA;
    static final float MAX_ANGLE_DELTA_DEG = 0.45F;
    static final double MAX_COMBINED_BOUNDARY_SHIFT = 0.85D;
    static final double STILL_POS_DELTA_SQ = 0.25D * 0.25D;
    static final float STILL_ANGLE_DELTA_DEG = 0.35F;
    static final int MOVING_MAX_CONSECUTIVE_REUSES = 4;
    static final float MIN_SUN_DOT = 0.999998F; // ~0.115 deg
    static final float MAX_PROJ_DELTA = 1.0E-5F;

    /** Sentinel for {@code stannum$boxMaxDist}: {@code boxCuller == null} (no box culling). */
    public static final float BOX_DIST_NONE = -2.0F;
    /** Sentinel for {@code stannum$boxMaxDist}: fallback to {@code boxCuller.isCulledSodium}. */
    public static final float BOX_DIST_FALLBACK = -1.0F;

    private static final int FRUSTUM_UNSUPPORTED = 0;
    private static final int FRUSTUM_ADVANCED = 1;
    private static final int FRUSTUM_REVERSED = 2;
    private static final int FRUSTUM_BOX_ONLY = 3;
    private static final int FRUSTUM_NON_CULLING = 4;
    private static final int FRUSTUM_CULL_ALL = 5;

    // Render-thread only circuit breaker (non-volatile so RenderRegion.getRenderList() avoids barriers).
    private static boolean runtimeTripped;

    private ShadowGraphReuseCompat() {}

    /** Zero-reflection accessor added to {@code BoxCuller} via postApply. */
    public interface BoxCullerAccess {
        double stannum$getMaxDistance();
    }

    /** Zero-reflection accessor added to {@code AdvancedShadowCullingFrustum} via postApply. */
    public interface AdvancedFrustumAccess {
        Object stannum$getBoxCuller();

        Vector3f stannum$getShadowLightVector();
    }

    /** Zero-reflection accessor added to {@code ReversedAdvancedShadowCullingFrustum} via postApply. */
    public interface ReversedFrustumAccess {
        Object stannum$getDistanceCuller();
    }

    /** Zero-reflection accessor added to {@code BoxCullingFrustum} via postApply. */
    public interface BoxFrustumAccess {
        Object stannum$getBoxCuller();
    }

    /** Mutable per-{@code RenderSectionManager} cache state (GC'd with the manager). */
    public static final class ManagerState {
        boolean valid;
        Object world;
        Object shadowRenderLists;
        boolean spectator;
        int renderDistance;
        int shadowRenderDistance;
        int irisShadowDistance;
        long epoch;
        int frustumKind;
        Class<?> frustumClass;
        double primaryMaxDist;
        double secondaryMaxDist;
        int camSecX;
        int camSecY;
        int camSecZ;
        double camX;
        double camY;
        double camZ;
        float camYaw;
        float camPitch;
        float projM00;
        float projM11;
        float projM22;
        float projM32;
        float sunX;
        float sunY;
        float sunZ;
        int reusedFrames;

        public void invalidate() {
            this.valid = false;
            this.world = null;
            this.shadowRenderLists = null;
            this.frustumClass = null;
            this.reusedFrames = 0;
        }
    }

    /** Immutable snapshot of shadow graph inputs used by pure decision logic and offline tests. */
    public record Snapshot(
            Object world,
            Object shadowRenderLists,
            boolean spectator,
            int renderDistance,
            int shadowRenderDistance,
            int irisShadowDistance,
            long epoch,
            int frustumKind,
            Class<?> frustumClass,
            double primaryMaxDist,
            double secondaryMaxDist,
            int camSecX,
            int camSecY,
            int camSecZ,
            double camX,
            double camY,
            double camZ,
            float camYaw,
            float camPitch,
            float projM00,
            float projM11,
            float projM22,
            float projM32,
            float sunX,
            float sunY,
            float sunZ
    ) {}

    public static boolean isReuseEnabled() {
        return REUSE_ENABLED && !runtimeTripped;
    }

    public static boolean isFlatFrustumEnabled() {
        return FLAT_FRUSTUM_ENABLED && !runtimeTripped;
    }

    public static int maxConsecutiveReuses() {
        return MAX_CONSECUTIVE_REUSES;
    }

    /** Called by patched {@code RenderRegion.getRenderList()} to isolate shadow render lists. */
    public static boolean shouldUseShadowRenderList() {
        return REUSE_ENABLED && !runtimeTripped && OculusShadowState.isShadowPass();
    }

    public static void invalidateState(ManagerState state) {
        if (state != null) {
            state.invalidate();
        }
    }

    /**
     * Checks whether the previously built shadow chunk graph can be safely reused on this frame.
     * Returns {@code true} only during an active shadow pass when all validity checks pass.
     */
    public static boolean tryReuseShadowGraph(
            ManagerState state,
            ClientLevel world,
            int renderDistance,
            SortedRenderLists shadowRenderLists,
            Map<ChunkUpdateType, ArrayDeque<RenderSection>> rebuildLists,
            Camera camera,
            Viewport viewport,
            boolean spectator,
            long epoch) {
        if (!REUSE_ENABLED || runtimeTripped || state == null || !state.valid
                || MAX_CONSECUTIVE_REUSES <= 0 || !OculusShadowState.isShadowPass()) {
            return false;
        }
        try {
            // Do NOT invalidate merely because background rebuildLists is non-empty: queued async builds
            // have not changed visible geometry yet; epoch bumps immediately once upload/add/remove completes.
            if (world == null || camera == null || viewport == null || shadowRenderLists == null
                    || state.shadowRenderLists != shadowRenderLists
                    || state.spectator != spectator
                    || FlawlessFrames.isActive()) {
                state.invalidate();
                return false;
            }
            return IrisBridge.tryReuse(state, world, shadowRenderLists, spectator,
                    renderDistance, camera, viewport, epoch, MAX_CONSECUTIVE_REUSES);
        } catch (Throwable failure) {
            runtimeTripped = true;
            state.invalidate();
            OptimizationWarnings.fallback("oculus:ShadowGraphReuse",
                    "me.jellysquid.mods.sodium.client.render.chunk.RenderSectionManager", failure);
            return false;
        }
    }

    /**
     * Records metadata after a fresh shadow chunk graph traversal completes.
     * Returns the (possibly lazily created) {@link ManagerState}.
     */
    public static ManagerState recordShadowGraphBuilt(
            ManagerState state,
            ClientLevel world,
            int renderDistance,
            SortedRenderLists shadowRenderLists,
            Map<ChunkUpdateType, ArrayDeque<RenderSection>> rebuildLists,
            Camera camera,
            Viewport viewport,
            boolean spectator,
            long epoch) {
        if (!REUSE_ENABLED || runtimeTripped || !OculusShadowState.isShadowPass()) {
            return state;
        }
        try {
            if (state == null) {
                state = new ManagerState();
            }
            if (world == null || camera == null || viewport == null || shadowRenderLists == null
                    || FlawlessFrames.isActive()) {
                state.invalidate();
                return state;
            }
            IrisBridge.record(state, world, shadowRenderLists, spectator,
                    renderDistance, camera, viewport, epoch);
            return state;
        } catch (Throwable failure) {
            runtimeTripped = true;
            if (state != null) {
                state.invalidate();
            }
            OptimizationWarnings.fallback("oculus:ShadowGraphReuse",
                    "me.jellysquid.mods.sodium.client.render.chunk.RenderSectionManager", failure);
            return state;
        }
    }

    /**
     * Pure reuse predicate shared by runtime and offline regression tests.
     * Mutates {@code state.reusedFrames} only on reuse hit; invalidates on structural mismatch.
     */
    public static boolean canReuse(ManagerState state, Snapshot current, int maxReuses) {
        if (state == null || !state.valid || current == null || maxReuses <= 0
                || current.frustumKind() == FRUSTUM_UNSUPPORTED) {
            return false;
        }
        if (state.reusedFrames >= maxReuses) {
            return false;
        }
        if (state.world != current.world()
                || state.shadowRenderLists != current.shadowRenderLists()
                || state.spectator != current.spectator()
                || state.renderDistance != current.renderDistance()
                || state.shadowRenderDistance != current.shadowRenderDistance()
                || state.irisShadowDistance != current.irisShadowDistance()
                || state.epoch != current.epoch()
                || state.frustumKind != current.frustumKind()
                || state.frustumClass != current.frustumClass()
                || Double.compare(state.primaryMaxDist, current.primaryMaxDist()) != 0
                || Double.compare(state.secondaryMaxDist, current.secondaryMaxDist()) != 0) {
            return false;
        }
        if (current.frustumKind() == FRUSTUM_CULL_ALL) {
            state.reusedFrames++;
            return true;
        }
        if (state.camSecX != current.camSecX()
                || state.camSecY != current.camSecY()
                || state.camSecZ != current.camSecZ()) {
            return false;
        }
        double dx = current.camX() - state.camX;
        double dy = current.camY() - state.camY;
        double dz = current.camZ() - state.camZ;
        double distSq = dx * dx + dy * dy + dz * dz;
        if (!(distSq <= MAX_POS_DELTA_SQ)) {
            return false;
        }
        boolean moving = distSq > STILL_POS_DELTA_SQ;
        if (current.frustumKind() == FRUSTUM_ADVANCED || current.frustumKind() == FRUSTUM_REVERSED) {
            float dYaw = wrapDegreesAbs(current.camYaw() - state.camYaw);
            float dPitch = Math.abs(current.camPitch() - state.camPitch);
            if (!(dYaw <= MAX_ANGLE_DELTA_DEG && dPitch <= MAX_ANGLE_DELTA_DEG)) {
                return false;
            }
            if (!(Math.abs(current.projM00() - state.projM00) <= MAX_PROJ_DELTA
                    && Math.abs(current.projM11() - state.projM11) <= MAX_PROJ_DELTA
                    && Math.abs(current.projM22() - state.projM22) <= MAX_PROJ_DELTA
                    && Math.abs(current.projM32() - state.projM32) <= MAX_PROJ_DELTA)) {
                return false;
            }
            float sunDot = state.sunX * current.sunX()
                    + state.sunY * current.sunY()
                    + state.sunZ * current.sunZ();
            if (!(sunDot >= MIN_SUN_DOT)) {
                return false;
            }
            double effectiveDist = effectiveShadowDistanceBlocks(current);
            double camAngleDeg = Math.hypot(dYaw, dPitch);
            if (camAngleDeg > STILL_ANGLE_DELTA_DEG) {
                moving = true;
            }
            double camAngleRad = Math.toRadians(camAngleDeg);
            double boundaryShift = Math.sqrt(distSq) + effectiveDist * camAngleRad;
            if (!(boundaryShift <= MAX_COMBINED_BOUNDARY_SHIFT)) {
                return false;
            }
        }
        int effectiveMaxReuses = moving ? Math.min(maxReuses, MOVING_MAX_CONSECUTIVE_REUSES) : maxReuses;
        if (state.reusedFrames >= effectiveMaxReuses) {
            return false;
        }
        state.reusedFrames++;
        return true;
    }

    /** Uses the actual box that rejects distant sections in this frustum. */
    public static double effectiveShadowDistanceBlocks(Snapshot current) {
        // Reversed frustums use the primary box for early acceptance, not for distance culling.
        double box = current.frustumKind() == FRUSTUM_REVERSED
                ? current.secondaryMaxDist() : current.primaryMaxDist();
        double terrain = Math.max(32.0D, current.renderDistance() * 16.0D);
        return box >= 0.0D ? Math.max(32.0D, Math.min(terrain, box)) : terrain;
    }

    public static void storeSnapshot(ManagerState state, Snapshot snap) {
        if (state == null || snap == null || snap.frustumKind() == FRUSTUM_UNSUPPORTED) {
            if (state != null) {
                state.invalidate();
            }
            return;
        }
        state.world = snap.world();
        state.shadowRenderLists = snap.shadowRenderLists();
        state.spectator = snap.spectator();
        state.renderDistance = snap.renderDistance();
        state.shadowRenderDistance = snap.shadowRenderDistance();
        state.irisShadowDistance = snap.irisShadowDistance();
        state.epoch = snap.epoch();
        state.frustumKind = snap.frustumKind();
        state.frustumClass = snap.frustumClass();
        state.primaryMaxDist = snap.primaryMaxDist();
        state.secondaryMaxDist = snap.secondaryMaxDist();
        state.camSecX = snap.camSecX();
        state.camSecY = snap.camSecY();
        state.camSecZ = snap.camSecZ();
        state.camX = snap.camX();
        state.camY = snap.camY();
        state.camZ = snap.camZ();
        state.camYaw = snap.camYaw();
        state.camPitch = snap.camPitch();
        state.projM00 = snap.projM00();
        state.projM11 = snap.projM11();
        state.projM22 = snap.projM22();
        state.projM32 = snap.projM32();
        state.sunX = snap.sunX();
        state.sunY = snap.sunY();
        state.sunZ = snap.sunZ();
        state.reusedFrames = 0;
        state.valid = true;
    }

    /**
     * Packs {@code Vector4f[0..planeCount-1]} into a flat primitive float array
     * {@code [x0, y0, z0, -w0, ...]} for L1-resident zero-indirection culling.
     * Returns {@code null} when disabled or if any plane is null/out of range.
     */
    public static float[] packPlanes(Vector4f[] planes, int planeCount) {
        if (!FLAT_FRUSTUM_ENABLED || runtimeTripped || planes == null
                || planeCount < 0 || planeCount > planes.length) {
            return null;
        }
        float[] packed = new float[planeCount << 2];
        for (int i = 0; i < planeCount; i++) {
            Vector4f p = planes[i];
            if (p == null) {
                return null;
            }
            int off = i << 2;
            packed[off] = p.x();
            packed[off + 1] = p.y();
            packed[off + 2] = p.z();
            packed[off + 3] = -p.w();
        }
        return packed;
    }

    /**
     * Extracts exact float box distance from a {@code BoxCuller}, or returns {@link #BOX_DIST_NONE}
     * if {@code boxCuller == null} or {@link #BOX_DIST_FALLBACK} if float conversion is inexact.
     */
    public static float extractExactBoxMaxDist(Object boxCuller) {
        if (boxCuller == null) {
            return BOX_DIST_NONE;
        }
        if (boxCuller instanceof BoxCullerAccess access) {
            double maxDist = access.stannum$getMaxDistance();
            float asFloat = (float) maxDist;
            if (maxDist >= 0.0D && Float.isFinite(asFloat) && (double) asFloat == maxDist) {
                return asFloat;
            }
        }
        return BOX_DIST_FALLBACK;
    }

    /**
     * Tests an AABB against flat-packed shadow clipping planes with last-rejecting-plane coherence.
     *
     * @return {@code -1} if the box intersects/lies inside all planes; otherwise the byte-aligned
     *         float offset ({@code >= 0}) of the rejecting plane to test first on the next section.
     */
    public static int testPackedPlanes(
            float[] packed,
            int packedLen,
            int firstOffset,
            float minX,
            float minY,
            float minZ,
            float maxX,
            float maxY,
            float maxZ) {
        if (firstOffset > 0 && firstOffset < packedLen) {
            float px = packed[firstOffset];
            float py = packed[firstOffset + 1];
            float pz = packed[firstOffset + 2];
            float negW = packed[firstOffset + 3];
            float dot = org.joml.Math.fma(px, px < 0.0F ? minX : maxX,
                    org.joml.Math.fma(py, py < 0.0F ? minY : maxY,
                            pz * (pz < 0.0F ? minZ : maxZ)));
            if (dot < negW) {
                return firstOffset;
            }
        }
        for (int i = 0; i < packedLen; i += 4) {
            if (i == firstOffset && firstOffset > 0) {
                continue;
            }
            float px = packed[i];
            float py = packed[i + 1];
            float pz = packed[i + 2];
            float negW = packed[i + 3];
            float dot = org.joml.Math.fma(px, px < 0.0F ? minX : maxX,
                    org.joml.Math.fma(py, py < 0.0F ? minY : maxY,
                            pz * (pz < 0.0F ? minZ : maxZ)));
            if (dot < negW) {
                return i;
            }
        }
        return -1;
    }

    static float wrapDegreesAbs(float delta) {
        float d = delta % 360.0F;
        if (d >= 180.0F) {
            d -= 360.0F;
        } else if (d < -180.0F) {
            d += 360.0F;
        }
        return Math.abs(d);
    }

    private static int parseMaxReuses() {
        String raw = System.getProperty(MAX_REUSE_FRAMES_PROPERTY);
        if (raw == null || raw.isEmpty()) {
            return 10;
        }
        try {
            int parsed = Integer.parseInt(raw.trim());
            return Math.max(0, Math.min(60, parsed));
        } catch (NumberFormatException ignored) {
            return 10;
        }
    }

    /**
     * Separate nested class holding all direct Iris/Oculus references so {@link ShadowGraphReuseCompat}
     * never triggers Iris class loading when Oculus/Mekalus is absent.
     */
    private static final class IrisBridge {
        static boolean tryReuse(
                ManagerState state,
                ClientLevel world,
                SortedRenderLists shadowRenderLists,
                boolean spectator,
                int renderDistance,
                Camera camera,
                Viewport viewport,
                long epoch,
                int maxReuses) {
            Snapshot current = capture(world, shadowRenderLists, spectator, renderDistance, camera, viewport, epoch);
            if (current == null) {
                state.invalidate();
                return false;
            }
            return canReuse(state, current, maxReuses);
        }

        static void record(
                ManagerState state,
                ClientLevel world,
                SortedRenderLists shadowRenderLists,
                boolean spectator,
                int renderDistance,
                Camera camera,
                Viewport viewport,
                long epoch) {
            Snapshot snap = capture(world, shadowRenderLists, spectator, renderDistance, camera, viewport, epoch);
            storeSnapshot(state, snap);
        }

        private static Snapshot capture(
                ClientLevel world,
                SortedRenderLists shadowRenderLists,
                boolean spectator,
                int renderDistance,
                Camera camera,
                Viewport viewport,
                long epoch) {
            Frustum frustum = ShadowRenderer.FRUSTUM;
            if (frustum == null) {
                return null;
            }
            Class<?> frustumClass = frustum.getClass();
            int kind;
            double primaryMaxDist = -1.0D;
            double secondaryMaxDist = -1.0D;
            float sunX = 0.0F;
            float sunY = 0.0F;
            float sunZ = 0.0F;
            float m00 = 0.0F;
            float m11 = 0.0F;
            float m22 = 0.0F;
            float m32 = 0.0F;

            if (frustumClass == AdvancedShadowCullingFrustum.class) {
                kind = FRUSTUM_ADVANCED;
                if (!(frustum instanceof AdvancedFrustumAccess access)) {
                    return null;
                }
                primaryMaxDist = readBoxMaxDist(access.stannum$getBoxCuller());
                if (primaryMaxDist == Double.NEGATIVE_INFINITY) {
                    return null;
                }
                Vector3f light = access.stannum$getShadowLightVector();
                if (light == null) {
                    return null;
                }
                double lenSq = (double) light.x() * light.x()
                        + (double) light.y() * light.y()
                        + (double) light.z() * light.z();
                if (!(lenSq > 1.0E-12D) || !Double.isFinite(lenSq)) {
                    return null;
                }
                float invLen = (float) (1.0D / Math.sqrt(lenSq));
                sunX = light.x() * invLen;
                sunY = light.y() * invLen;
                sunZ = light.z() * invLen;
                Matrix4f proj = CapturedRenderingState.INSTANCE.getGbufferProjection();
                if (proj == null) {
                    return null;
                }
                m00 = proj.m00();
                m11 = proj.m11();
                m22 = proj.m22();
                m32 = proj.m32();
            } else if (frustumClass == ReversedAdvancedShadowCullingFrustum.class) {
                kind = FRUSTUM_REVERSED;
                if (!(frustum instanceof AdvancedFrustumAccess access)
                        || !(frustum instanceof ReversedFrustumAccess rev)) {
                    return null;
                }
                primaryMaxDist = readBoxMaxDist(access.stannum$getBoxCuller());
                secondaryMaxDist = readBoxMaxDist(rev.stannum$getDistanceCuller());
                if (primaryMaxDist == Double.NEGATIVE_INFINITY || secondaryMaxDist == Double.NEGATIVE_INFINITY) {
                    return null;
                }
                Vector3f light = access.stannum$getShadowLightVector();
                if (light == null) {
                    return null;
                }
                double lenSq = (double) light.x() * light.x()
                        + (double) light.y() * light.y()
                        + (double) light.z() * light.z();
                if (!(lenSq > 1.0E-12D) || !Double.isFinite(lenSq)) {
                    return null;
                }
                float invLen = (float) (1.0D / Math.sqrt(lenSq));
                sunX = light.x() * invLen;
                sunY = light.y() * invLen;
                sunZ = light.z() * invLen;
                Matrix4f proj = CapturedRenderingState.INSTANCE.getGbufferProjection();
                if (proj == null) {
                    return null;
                }
                m00 = proj.m00();
                m11 = proj.m11();
                m22 = proj.m22();
                m32 = proj.m32();
            } else if (frustumClass == BoxCullingFrustum.class) {
                kind = FRUSTUM_BOX_ONLY;
                if (!(frustum instanceof BoxFrustumAccess access)) {
                    return null;
                }
                primaryMaxDist = readBoxMaxDist(access.stannum$getBoxCuller());
                if (primaryMaxDist == Double.NEGATIVE_INFINITY) {
                    return null;
                }
            } else if (frustumClass == NonCullingFrustum.class) {
                kind = FRUSTUM_NON_CULLING;
            } else if (frustumClass == CullEverythingFrustum.class) {
                kind = FRUSTUM_CULL_ALL;
            } else {
                return null;
            }

            CameraTransform transform = viewport.getTransform();
            SectionPos chunkCoord = viewport.getChunkCoord();
            if (transform == null || chunkCoord == null) {
                return null;
            }
            double camX = transform.x;
            double camY = transform.y;
            double camZ = transform.z;
            int irisDist = IrisVideoSettings.getOverriddenShadowDistance(IrisVideoSettings.shadowDistance);
            return new Snapshot(
                    world,
                    shadowRenderLists,
                    spectator,
                    renderDistance,
                    ShadowRenderer.renderDistance,
                    irisDist,
                    epoch,
                    kind,
                    frustumClass,
                    primaryMaxDist,
                    secondaryMaxDist,
                    chunkCoord.m_123341_(),
                    chunkCoord.m_123342_(),
                    chunkCoord.m_123343_(),
                    camX,
                    camY,
                    camZ,
                    camera.m_90590_(),
                    camera.m_90589_(),
                    m00,
                    m11,
                    m22,
                    m32,
                    sunX,
                    sunY,
                    sunZ
            );
        }

        private static double readBoxMaxDist(Object boxCuller) {
            if (boxCuller == null) {
                return -1.0D;
            }
            if (boxCuller instanceof BoxCullerAccess access) {
                return access.stannum$getMaxDistance();
            }
            return Double.NEGATIVE_INFINITY;
        }
    }
}
