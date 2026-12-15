package io.github.stannummc.stannum.compat.oculus;

import io.github.stannummc.stannum.compat.OptimizationWarnings;

import net.irisshaders.iris.gl.blending.BufferBlendOverride;

import java.util.List;

/**
 * Deoptimization-free dispatcher for Oculus/Mekalus {@code ExtendedShader.bufferBlendOverrides}.
 *
 * <p>When a shaderpack without buffer blend overrides runs for a long time before hot-switching to
 * a shaderpack that uses overrides, C2 compiles {@code if (this.hasOverrides) list.forEach(...)} as
 * an {@code unstable_if} uncommon trap that can degrade into {@code action=none} (trapping on every
 * draw call). Pre-priming a 3-class megamorphic dispatch table indexed branchlessly by
 * {@code (length | -length) >>> 31} keeps {@code ExtendedShader.apply()} completely branch-free
 * and immune to both {@code unstable_if} and {@code class_check} traps across any shaderpack switch.
 */
public final class OculusShaderCompat {
    public static final BufferBlendOverride[] EMPTY_OVERRIDES = new BufferBlendOverride[0];

    private interface OverrideRunner {
        void run(BufferBlendOverride[] overrides);
    }

    private static final class NoopRunnerA implements OverrideRunner {
        @Override
        public void run(BufferBlendOverride[] overrides) {}
    }

    private static final class NoopRunnerB implements OverrideRunner {
        @Override
        public void run(BufferBlendOverride[] overrides) {}
    }

    private static final class LoopRunner implements OverrideRunner {
        @Override
        public void run(BufferBlendOverride[] overrides) {
            for (int i = 0, n = overrides.length; i < n; i++) {
                overrides[i].apply();
            }
        }
    }

    private static final OverrideRunner[] RUNNERS = new OverrideRunner[] {
            new NoopRunnerA(),
            new LoopRunner()
    };

    private static volatile boolean fastDispatchDisabled;

    static {
        try {
            // Warm dispatch() across all 3 concrete OverrideRunner types using EMPTY_OVERRIDES
            // (zero OpenGL calls) so HotSpot profiles dispatch() as megamorphic before any shader runs.
            OverrideRunner[] warm = new OverrideRunner[] {
                    RUNNERS[0],
                    new NoopRunnerB(),
                    RUNNERS[1]
            };
            for (int i = 0; i < 3000; i++) {
                dispatch(warm[i % 3], EMPTY_OVERRIDES);
            }
        } catch (Throwable failure) {
            fastDispatchDisabled = true;
            OptimizationWarnings.fallback("oculus:ExtendedShaderDeopt",
                    "net.irisshaders.iris.pipeline.programs.ExtendedShader", failure);
        }
    }

    private OculusShaderCompat() {}

    public static BufferBlendOverride[] snapshotOverrides(List<BufferBlendOverride> list) {
        if (list == null || list.isEmpty()) {
            return EMPTY_OVERRIDES;
        }
        try {
            return list.toArray(new BufferBlendOverride[0]);
        } catch (Throwable failure) {
            OptimizationWarnings.fallback("oculus:ExtendedShaderDeopt",
                    "net.irisshaders.iris.pipeline.programs.ExtendedShader", failure);
            return null;
        }
    }

    public static void applyBufferBlendOverrides(BufferBlendOverride[] overrides) {
        applyBufferBlendOverrides(overrides, null);
    }

    public static void applyBufferBlendOverrides(
            BufferBlendOverride[] overrides, List<BufferBlendOverride> fallbackList) {
        if (fastDispatchDisabled || overrides == null) {
            applyFallbackList(fallbackList);
            return;
        }
        try {
            int n = overrides.length;
            dispatch(RUNNERS[(n | -n) >>> 31], overrides);
        } catch (Throwable failure) {
            fastDispatchDisabled = true;
            OptimizationWarnings.fallback("oculus:ExtendedShaderDeopt",
                    "net.irisshaders.iris.pipeline.programs.ExtendedShader", failure);
            if (failure instanceof LinkageError || failure instanceof ArrayIndexOutOfBoundsException) {
                applyFallbackList(fallbackList);
                return;
            }
            throw failure;
        }
    }

    private static void applyFallbackList(List<BufferBlendOverride> fallbackList) {
        if (fallbackList == null || fallbackList.isEmpty()) {
            return;
        }
        for (int i = 0, n = fallbackList.size(); i < n; i++) {
            fallbackList.get(i).apply();
        }
    }

    private static void dispatch(OverrideRunner runner, BufferBlendOverride[] overrides) {
        runner.run(overrides);
    }
}
