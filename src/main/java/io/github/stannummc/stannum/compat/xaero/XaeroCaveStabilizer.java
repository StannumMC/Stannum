package io.github.stannummc.stannum.compat.xaero;

import io.github.stannummc.stannum.engine.BytecodeProbe;
import net.minecraft.world.level.Level;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;

/**
 * Roof-anchored Y-axis cave-layer stabilizer and render-thread synchronous scan budget constants
 * for Xaero's Minimap and Xaero's World Map.
 *
 * <p>Prevents +/-1..3 block vertical motion (jumping, stairs, uneven cave floors) from shifting
 * {@code caveStart} every frame and invalidating cave map tiles, while immediately advancing when:
 * <ul>
 *   <li>returning to open sky ({@link Integer#MAX_VALUE}) or disabled sentinel ({@link Integer#MIN_VALUE}),</li>
 *   <li>switching worlds or dimensions (tracked strictly via identity hashes with zero {@link Level} retention),</li>
 *   <li>the player's eye block reaches or rises into the stabilized ceiling slice ({@code eyeBlockY >= stableCaving}),</li>
 *   <li>or cave ceiling / vertical elevation changes by {@code >= 4} blocks.</li>
 * </ul>
 */
public final class XaeroCaveStabilizer {
    /** Upstream surface synchronous render-thread budget (~4.35 ms/frame), restored when still or in GUI. */
    public static final long UPSTREAM_RENDER_BUDGET_NS_PER_MS = 86960L;
    /** Default surface budget matching 3.7-dev full drain speed when still or viewing GuiMap. */
    public static final long DEFAULT_RENDER_BUDGET_NS_PER_MS = UPSTREAM_RENDER_BUDGET_NS_PER_MS;
    /** Paced synchronous surface budget active only while camera is actively moving or rotating (~1.2 ms). */
    public static final long MOVING_RENDER_BUDGET_NS_PER_MS = 24000L;
    public static final String RENDER_BUDGET_PROPERTY = "stannum.xaeroRenderBudgetNsPerMs";
    private static final boolean EXPLICIT_RENDER_BUDGET = System.getProperty(RENDER_BUDGET_PROPERTY) != null;
    private static final long CONFIGURED_RENDER_BUDGET_NS_PER_MS = readRenderBudget();

    /** Smoothed cave-mode synchronous render-thread budget multiplier: 50 * 21,000 ns = 1.050 ms per mod. */
    public static final long CAVE_RENDER_BUDGET_NS_PER_MS = 21000L;

    /** Minimum vertical / ceiling shift (in blocks) required to re-slice cave layers when below the ceiling. */
    public static final int HYSTERESIS_BLOCKS = 4;

    public static long renderBudgetNsPerMs() {
        if (!EXPLICIT_RENDER_BUDGET && XaeroFastMapCompat.isPacingActive()) {
            return MOVING_RENDER_BUDGET_NS_PER_MS;
        }
        return CONFIGURED_RENDER_BUDGET_NS_PER_MS;
    }

    private static long readRenderBudget() {
        long configured = Long.getLong(RENDER_BUDGET_PROPERTY, DEFAULT_RENDER_BUDGET_NS_PER_MS);
        return Math.max(1_000L, Math.min(UPSTREAM_RENDER_BUDGET_NS_PER_MS, configured));
    }

    private static final State MINIMAP_STATE = new State();
    private static final State WORLD_MAP_STATE = new State();
    private static volatile ManualModeHandles cachedManualHandles;

    private record ManualModeHandles(
            ClassLoader loader,
            MethodHandle sessionGetter,
            MethodHandle processorGetter,
            MethodHandle manualCaveGetter,
            boolean usable
    ) {}

    private XaeroCaveStabilizer() {}

    /**
     * Resolves {@code minimapWriter.minimapSession.getProcessor().isManualCaveMode()} for Xaero's Minimap 26.6+,
     * returning {@code null} if unavailable so callers fall back safely without modifying upstream return values.
     */
    public static Boolean resolveManualCaveMode(Object minimapWriter) {
        if (minimapWriter == null) {
            return null;
        }
        ClassLoader loader = minimapWriter.getClass().getClassLoader();
        ManualModeHandles handles = cachedManualHandles;
        if (handles == null || handles.loader != loader) {
            handles = buildManualModeHandles(minimapWriter.getClass(), loader);
            cachedManualHandles = handles;
        }
        if (!handles.usable) {
            return null;
        }
        try {
            Object session = handles.sessionGetter.invoke(minimapWriter);
            if (session == null) {
                return null;
            }
            Object processor = handles.processorGetter.invoke(session);
            if (processor == null) {
                return null;
            }
            return (boolean) handles.manualCaveGetter.invokeExact(processor);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static ManualModeHandles buildManualModeHandles(Class<?> writerClass, ClassLoader loader) {
        try {
            Field sessionField = writerClass.getDeclaredField("minimapSession");
            sessionField.setAccessible(true);
            MethodHandle sessionGetter = MethodHandles.lookup().unreflectGetter(sessionField);
            Class<?> sessionClass = sessionField.getType();
            Class<?> processorClass = Class.forName("xaero.common.minimap.MinimapProcessor", false, loader);
            MethodHandles.Lookup publicLookup = MethodHandles.publicLookup();
            MethodHandle processorGetter = publicLookup.findVirtual(
                    sessionClass, "getProcessor", MethodType.methodType(processorClass));
            MethodHandle manualGetter = publicLookup.findVirtual(
                            processorClass, "isManualCaveMode", MethodType.methodType(boolean.class))
                    .asType(MethodType.methodType(boolean.class, Object.class));
            return new ManualModeHandles(loader, sessionGetter, processorGetter, manualGetter, true);
        } catch (Throwable ignored) {
            return new ManualModeHandles(loader, null, null, null, false);
        }
    }

    public static State newState() {
        return new State();
    }

    public static int stabilizeMinimap(Level level, double playerY, int rawCaving) {
        return MINIMAP_STATE.stabilize(level, playerY, rawCaving);
    }

    public static int stabilizeWorldMap(Level level, double playerY, int rawCaving) {
        return WORLD_MAP_STATE.stabilize(level, playerY, rawCaving);
    }

    public static void resetMinimap() {
        MINIMAP_STATE.reset();
    }

    public static void resetWorldMap() {
        WORLD_MAP_STATE.reset();
    }

    /**
     * Verifies via non-loading ASM inspection that {@code className.methodName(methodDesc)} contains
     * {@code expected} as an {@code LDC} {@code long} constant exactly once.
     */
    public static boolean hasSingleLongConstant(
            BytecodeProbe probe,
            String className,
            String methodName,
            String methodDesc,
            long expected
    ) {
        if (probe == null) {
            return false;
        }
        ClassNode node = probe.findClass(className);
        if (node == null || node.methods == null) {
            return false;
        }
        int matches = 0;
        for (MethodNode method : node.methods) {
            if (!method.name.equals(methodName)
                    || (methodDesc != null && !method.desc.equals(methodDesc))
                    || method.instructions == null) {
                continue;
            }
            for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof LdcInsnNode ldc && ldc.cst instanceof Long value && value == expected) {
                    if (++matches > 1) {
                        return false;
                    }
                }
            }
        }
        return matches == 1;
    }

    public static final class State {
        private int levelIdentity;
        private int dimensionIdentity;
        private int stableCaving = Integer.MAX_VALUE;

        State() {}

        public synchronized void reset() {
            this.levelIdentity = 0;
            this.dimensionIdentity = 0;
            this.stableCaving = Integer.MAX_VALUE;
        }

        public int stabilize(Level level, double playerY, int rawCaving) {
            if (level == null || !Double.isFinite(playerY)) {
                reset();
                return rawCaving;
            }
            int levelId = System.identityHashCode(level);
            if (levelId == 0) {
                levelId = 1;
            }
            Object dimKey = level.m_46472_();
            int dimId = dimKey != null ? System.identityHashCode(dimKey) : 0;
            return stabilize(levelId, dimId, playerY, rawCaving);
        }

        public synchronized int stabilize(int levelId, int dimensionId, double playerY, int rawCaving) {
            if (levelId == 0
                    || !Double.isFinite(playerY)
                    || rawCaving == Integer.MAX_VALUE
                    || rawCaving == Integer.MIN_VALUE) {
                this.levelIdentity = levelId;
                this.dimensionIdentity = dimensionId;
                this.stableCaving = Integer.MAX_VALUE;
                return rawCaving;
            }

            if (levelId != this.levelIdentity || dimensionId != this.dimensionIdentity) {
                this.levelIdentity = levelId;
                this.dimensionIdentity = dimensionId;
                this.stableCaving = rawCaving;
                return rawCaving;
            }

            int currentStable = this.stableCaving;
            int floorY = (int) playerY;
            if (playerY < (double) floorY) {
                floorY--;
            }
            int eyeBlockY = floorY + 1;
            if (currentStable == Integer.MAX_VALUE
                    || eyeBlockY >= currentStable
                    || rawCaving < eyeBlockY
                    || Math.abs((long) rawCaving - (long) currentStable) >= HYSTERESIS_BLOCKS) {
                this.stableCaving = rawCaving;
                return rawCaving;
            }
            return currentStable;
        }
    }
}
