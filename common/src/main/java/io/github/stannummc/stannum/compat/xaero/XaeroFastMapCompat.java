package io.github.stannummc.stannum.compat.xaero;

import net.minecraft.client.Minecraft;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.chunk.LevelChunk;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.lang.reflect.Field;
import java.util.Arrays;

/**
 * Visually lossless runtime helpers for Xaero's WorldMap and Minimap hot paths
 * ({@code -Dstannum.xaeroFastMap=false} to disable,
 * {@code -Dstannum.xaeroUploadPacing=false} to disable movement/heavy-frame upload pacing):
 * <ol>
 *   <li>An idle texture check in {@code MapProcessor.onRenderProcess}, and adaptive pacing for
 *       unbudgeted {@code LeafRegionTexture.preUpload} ({@code MapTileChunk.updateBuffers}) bursts
 *       during active camera movement or rotation (full unlimited throughput while standing still
 *       or viewing a screen such as {@code GuiMap}, even under shader frame times).</li>
 *   <li>Zero-allocation identity cache for {@code BiomeColorCalculator.getBiomeColor}
 *       {@code Registry.get(ResourceKey<Biome>)} lookups (eliminating {@code HashMap.hash} /
 *       {@code ResourceKey.equals} / {@code TreeNode.getTreeNode} inside pixel blend loops).</li>
 *   <li>Zero-reflection {@link VarHandle} access to {@code LevelChunk.xaero_wm_chunkClean}
 *       (eliminating {@code AccessibleObject.checkAccess} + {@code Boolean} boxing).</li>
 * </ol>
 */
public final class XaeroFastMapCompat {
    public static final String PROPERTY = "stannum.xaeroFastMap";
    public static final String UPLOAD_PACING_PROPERTY = "stannum.xaeroUploadPacing";

    private static final boolean ENABLED =
            Boolean.parseBoolean(System.getProperty(PROPERTY, "true"));
    private static final boolean UPLOAD_PACING_ENABLED =
            Boolean.parseBoolean(System.getProperty(UPLOAD_PACING_PROPERTY, "true"));

    /** Frame interval threshold (14 ms, ~71 FPS) treated as heavy load for upload pacing. */
    static final long HEAVY_FRAME_NS = 14_000_000L;
    /** Ignore frame gaps above 250 ms (pause/world load) so pacing does not stick after resumes. */
    private static final long MAX_TRACKED_GAP_NS = 250_000_000L;
    /** Maximum wall time allowed for additional buffer updates after the first per frame (0.6 ms). */
    static final long BUFFER_UPDATE_BUDGET_NS = 600_000L;
    private static final int MOVING_COOLDOWN_FRAMES = 10;
    private static final double MOTION_POS_SQ_THRESHOLD = 0.0004D; // 0.02 blocks/frame
    private static final float MOTION_ANGLE_DEG_THRESHOLD = 0.15F;

    /** Zero-reflection accessor added to {@code LeafRegionTexture} via {@code postApply}. */
    public interface LeafTextureAccess {
        /** 0 for idle, 1 for a ready upload, or 2 for a buffer update. */
        int stannum$uploadWork();
    }

    // Render-thread per-frame clock and adaptive preUpload pacing state.
    private static long lastRenderProcessNs;
    private static long emaFrameNs;
    private static int movingCooldownFrames;
    private static boolean pacingActive;
    private static int maxBufferUpdatesThisFrame = Integer.MAX_VALUE;
    private static int bufferUpdatesThisFrame;
    private static long firstBufferUpdateStartNs;

    // Camera motion tracking (strictly identity hash + primitive coordinates; zero Entity/Level retention).
    private static int lastCamLevelIdentity;
    private static boolean hasLastCamera;
    private static double lastCamX;
    private static double lastCamY;
    private static double lastCamZ;
    private static float lastCamYaw;
    private static float lastCamPitch;

    // Render-thread biome registry lookup cache (1-entry MRU + 32-slot direct-mapped identity table).
    private static final int BIOME_CACHE_MASK = 31;
    private static final Object BIOME_NULL_SENTINEL = new Object();
    private static Registry<?> cachedBiomeRegistry;
    private static ResourceKey<?> lastBiomeKey;
    private static Object lastBiomeValue;
    private static final ResourceKey<?>[] BIOME_KEYS = new ResourceKey<?>[BIOME_CACHE_MASK + 1];
    private static final Object[] BIOME_VALS = new Object[BIOME_CACHE_MASK + 1];

    // Lazily resolved VarHandle for LevelChunk.xaero_wm_chunkClean (injected by Xaero CoreMod).
    private static volatile VarHandle chunkCleanHandle;
    private static volatile Field chunkCleanFallbackField;
    private static volatile boolean chunkCleanResolved;

    private XaeroFastMapCompat() {}

    public static boolean isEnabled() {
        return ENABLED;
    }

    public static boolean isUploadPacingEnabled() {
        return ENABLED && UPLOAD_PACING_ENABLED;
    }

    public static boolean isPacingActive() {
        return pacingActive;
    }

    public static void beginRenderProcess() {
        bufferUpdatesThisFrame = 0;
        firstBufferUpdateStartNs = 0L;
        if (!ENABLED || !UPLOAD_PACING_ENABLED) {
            pacingActive = false;
            maxBufferUpdatesThisFrame = Integer.MAX_VALUE;
            return;
        }
        long nowNs = System.nanoTime();
        int motionState = ClientMotionBridge.sampleMotionAndScreen();
        boolean screenOpen = motionState < 0;
        boolean movedThisFrame = motionState > 0;
        updatePacingState(nowNs, screenOpen, movedThisFrame);
    }

    /** Deterministic testing entry point exercising pacing state without booting {@code Minecraft}. */
    public static void beginRenderProcessForTesting(long nowNs, boolean screenOpen, boolean movedThisFrame) {
        bufferUpdatesThisFrame = 0;
        firstBufferUpdateStartNs = 0L;
        if (!ENABLED || !UPLOAD_PACING_ENABLED) {
            pacingActive = false;
            maxBufferUpdatesThisFrame = Integer.MAX_VALUE;
            return;
        }
        updatePacingState(nowNs, screenOpen, movedThisFrame);
    }

    private static void updatePacingState(long nowNs, boolean screenOpen, boolean movedThisFrame) {
        long deltaNs = 0L;
        if (lastRenderProcessNs != 0L && nowNs > lastRenderProcessNs) {
            long rawDelta = nowNs - lastRenderProcessNs;
            if (rawDelta <= MAX_TRACKED_GAP_NS) {
                deltaNs = rawDelta;
                emaFrameNs = emaFrameNs == 0L ? rawDelta : ((emaFrameNs * 3L + rawDelta) >>> 2);
            } else {
                emaFrameNs = 0L;
            }
        }
        lastRenderProcessNs = nowNs;

        if (screenOpen) {
            movingCooldownFrames = 0;
            pacingActive = false;
            maxBufferUpdatesThisFrame = Integer.MAX_VALUE;
            return;
        }
        if (movedThisFrame) {
            movingCooldownFrames = MOVING_COOLDOWN_FRAMES;
        } else if (movingCooldownFrames > 0) {
            movingCooldownFrames--;
        }

        boolean heavyFrame = deltaNs >= HEAVY_FRAME_NS || emaFrameNs >= HEAVY_FRAME_NS;
        boolean moving = movingCooldownFrames > 0;
        // Only pace during actual camera movement/rotation: steady shader or world-join frames while
        // standing still must keep full unlimited drain throughput so post-join FPS stabilizes rapidly.
        pacingActive = moving;
        if (!pacingActive) {
            maxBufferUpdatesThisFrame = Integer.MAX_VALUE;
        } else {
            maxBufferUpdatesThisFrame = heavyFrame ? 1 : 2;
        }
    }

    /**
     * Returns {@code false} for idle {@code LeafRegionTexture} instances that have neither
     * {@code shouldUpload()} nor {@code tileChunk.getToUpdateBuffers()}, allowing
     * {@code MapProcessor.onRenderProcess} to skip {@code System.nanoTime()} and {@code preUpload()}.
     *
     * <p>When active camera movement or heavy frames trigger upload pacing, excess
     * {@code toUpdateBuffers == true} leaves are cleanly deferred to the next frame while
     * {@code LeafRegionTexture.postUpload} preserves their source tiles intact.
     * Already-built {@code shouldUpload()} textures and non-leaf textures are never deferred here.
     */
    public static boolean needsUploadWork(Object texture) {
        if (!ENABLED) {
            return true;
        }
        if (texture instanceof LeafTextureAccess leaf) {
            int work = leaf.stannum$uploadWork();
            if (work != 2 || !pacingActive) {
                return work != 0;
            }
            int count = bufferUpdatesThisFrame;
            if (count >= maxBufferUpdatesThisFrame) {
                return false;
            }
            long nowNs = System.nanoTime();
            if (count == 0) {
                firstBufferUpdateStartNs = nowNs;
            } else if (nowNs - firstBufferUpdateStartNs >= BUFFER_UPDATE_BUDGET_NS) {
                return false;
            }
            bufferUpdatesThisFrame = count + 1;
        }
        return true;
    }

    /**
     * Identity-cached replacement for {@code biomeRegistry.get(ResourceKey<Biome>)} inside
     * {@code BiomeColorCalculator.getBiomeColor}. {@link ResourceKey} instances are globally
     * interned singletons; cache auto-clears whenever the {@link Registry} reference changes.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static Object lookupBiome(Registry<?> registry, ResourceKey<?> key) {
        if (registry == null || key == null) {
            return registry == null ? null : ((Registry) registry).m_6246_(key);
        }
        if (!ENABLED) {
            return ((Registry) registry).m_6246_(key);
        }
        if (registry == cachedBiomeRegistry) {
            if (key == lastBiomeKey) {
                Object v = lastBiomeValue;
                return v == BIOME_NULL_SENTINEL ? null : v;
            }
            int slot = (System.identityHashCode(key) >>> 4) & BIOME_CACHE_MASK;
            if (BIOME_KEYS[slot] == key) {
                Object v = BIOME_VALS[slot];
                lastBiomeKey = key;
                lastBiomeValue = v;
                return v == BIOME_NULL_SENTINEL ? null : v;
            }
            Object computed = ((Registry) registry).m_6246_(key);
            Object stored = computed != null ? computed : BIOME_NULL_SENTINEL;
            BIOME_KEYS[slot] = key;
            BIOME_VALS[slot] = stored;
            lastBiomeKey = key;
            lastBiomeValue = stored;
            return computed;
        }
        // New world / dimension biome registry: reset table cleanly with zero stale retention.
        Arrays.fill(BIOME_KEYS, null);
        Arrays.fill(BIOME_VALS, null);
        cachedBiomeRegistry = registry;
        Object computed = ((Registry) registry).m_6246_(key);
        Object stored = computed != null ? computed : BIOME_NULL_SENTINEL;
        int slot = (System.identityHashCode(key) >>> 4) & BIOME_CACHE_MASK;
        BIOME_KEYS[slot] = key;
        BIOME_VALS[slot] = stored;
        lastBiomeKey = key;
        lastBiomeValue = stored;
        return computed;
    }

    /** Zero-reflection read of {@code LevelChunk.xaero_wm_chunkClean}. */
    public static boolean isChunkClean(Object chunk) {
        if (chunk == null) {
            return false;
        }
        if (!chunkCleanResolved) {
            resolveChunkClean();
        }
        VarHandle vh = chunkCleanHandle;
        if (vh != null) {
            return (boolean) vh.get(chunk);
        }
        Field f = chunkCleanFallbackField;
        if (f != null) {
            try {
                return f.getBoolean(chunk);
            } catch (IllegalAccessException e) {
                throw new RuntimeException(e);
            }
        }
        return false;
    }

    /** Zero-reflection write of {@code LevelChunk.xaero_wm_chunkClean}. */
    public static void setChunkClean(Object chunk, boolean clean) {
        if (chunk == null) {
            return;
        }
        if (!chunkCleanResolved) {
            resolveChunkClean();
        }
        VarHandle vh = chunkCleanHandle;
        if (vh != null) {
            vh.set(chunk, clean);
            return;
        }
        Field f = chunkCleanFallbackField;
        if (f != null) {
            try {
                f.setBoolean(chunk, clean);
            } catch (IllegalAccessException e) {
                throw new RuntimeException(e);
            }
        }
    }

    private static void resolveChunkClean() {
        try {
            Field f = XaeroCoreFieldBridge.getChunkCleanField();
            if (f == null) {
                f = LevelChunk.class.getDeclaredField("xaero_wm_chunkClean");
            }
            f.setAccessible(true);
            chunkCleanFallbackField = f;
            try {
                VarHandle vh = MethodHandles.privateLookupIn(f.getDeclaringClass(), MethodHandles.lookup())
                        .unreflectVarHandle(f);
                chunkCleanHandle = vh;
            } catch (Throwable ignored) {
                // Keep direct primitive Field.getBoolean/setBoolean fallback (still avoids Boolean boxing).
            }
        } catch (Throwable ignored) {
        } finally {
            chunkCleanResolved = true;
        }
    }

    public static void clearCachesForTesting() {
        lastRenderProcessNs = 0L;
        emaFrameNs = 0L;
        movingCooldownFrames = 0;
        pacingActive = false;
        maxBufferUpdatesThisFrame = Integer.MAX_VALUE;
        bufferUpdatesThisFrame = 0;
        firstBufferUpdateStartNs = 0L;
        lastCamLevelIdentity = 0;
        hasLastCamera = false;
        lastCamX = 0.0D;
        lastCamY = 0.0D;
        lastCamZ = 0.0D;
        lastCamYaw = 0.0F;
        lastCamPitch = 0.0F;
        cachedBiomeRegistry = null;
        lastBiomeKey = null;
        lastBiomeValue = null;
        Arrays.fill(BIOME_KEYS, null);
        Arrays.fill(BIOME_VALS, null);
        chunkCleanHandle = null;
        chunkCleanFallbackField = null;
        chunkCleanResolved = false;
    }

    private static float wrapDegreesAbs(float delta) {
        float d = delta % 360.0F;
        if (d >= 180.0F) {
            d -= 360.0F;
        } else if (d < -180.0F) {
            d += 360.0F;
        }
        return Math.abs(d);
    }

    /**
     * Isolated helper so offline unit tests that never boot {@link Minecraft} do not fail on
     * static client access. Returns {@code -1} when a GUI screen is open (e.g. {@code GuiMap}),
     * {@code 1} when the camera entity moved or rotated this frame, or {@code 0} when still.
     */
    private static final class ClientMotionBridge {
        static int sampleMotionAndScreen() {
            try {
                Minecraft mc = Minecraft.m_91087_();
                if (mc == null) {
                    return 0;
                }
                if (mc.f_91080_ != null) {
                    hasLastCamera = false;
                    return -1;
                }
                Object level = mc.f_91073_;
                Entity cam = mc.m_91288_();
                if (level == null || cam == null) {
                    lastCamLevelIdentity = 0;
                    hasLastCamera = false;
                    return 0;
                }
                int levelId = System.identityHashCode(level);
                double x = cam.m_20185_();
                double y = cam.m_20186_();
                double z = cam.m_20189_();
                float yaw = cam.m_146908_();
                float pitch = cam.m_146909_();
                boolean moved = false;
                if (hasLastCamera && levelId == lastCamLevelIdentity) {
                    double dx = x - lastCamX;
                    double dy = y - lastCamY;
                    double dz = z - lastCamZ;
                    double distSq = dx * dx + dy * dy + dz * dz;
                    moved = distSq > MOTION_POS_SQ_THRESHOLD
                            || wrapDegreesAbs(yaw - lastCamYaw) > MOTION_ANGLE_DEG_THRESHOLD
                            || Math.abs(pitch - lastCamPitch) > MOTION_ANGLE_DEG_THRESHOLD;
                }
                lastCamLevelIdentity = levelId;
                lastCamX = x;
                lastCamY = y;
                lastCamZ = z;
                lastCamYaw = yaw;
                lastCamPitch = pitch;
                hasLastCamera = true;
                return moved ? 1 : 0;
            } catch (Throwable ignored) {
                return 0;
            }
        }
    }

    /** Isolated helper so {@link XaeroFastMapCompat} never loads Xaero classes when absent. */
    private static final class XaeroCoreFieldBridge {
        static Field getChunkCleanField() {
            try {
                xaero.map.core.XaeroWorldMapCore.ensureField();
                return xaero.map.core.XaeroWorldMapCore.chunkCleanField;
            } catch (Throwable ignored) {
                return null;
            }
        }
    }
}
