package io.github.stannummc.stannum.compat.oculus;

import io.github.stannummc.stannum.compat.OptimizationWarnings;

import net.irisshaders.iris.shadows.ShadowRenderingState;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * Zero-classload bridge to Iris/Oculus/Mekalus shadow pass state.
 * Returns {@code false} without loading any Iris classes when Oculus is absent.
 */
public final class OculusShadowState {
    // Render-thread-only availability flag (initialized once during <clinit>; intentionally non-volatile
    // so RenderRegion.getRenderList() pays zero LoadLoad barrier when shaders are off).
    private static boolean shadowStateUsable = probeShadowState();

    private OculusShadowState() {}

    public static boolean isAvailable() {
        return shadowStateUsable;
    }

    public static boolean isShadowPass() {
        if (!shadowStateUsable) {
            return false;
        }
        try {
            return Bridge.areShadowsCurrentlyBeingRendered();
        } catch (Throwable failure) {
            return handleShadowStateFailure(failure);
        }
    }

    private static boolean handleShadowStateFailure(Throwable failure) {
        shadowStateUsable = false;
        OptimizationWarnings.fallback("oculus:ShadowRenderingState",
                "net.irisshaders.iris.shadows.ShadowRenderingState", failure);
        return false;
    }

    private static boolean probeShadowState() {
        try {
            Class<?> cls = Class.forName(
                    "net.irisshaders.iris.shadows.ShadowRenderingState",
                    false,
                    OculusShadowState.class.getClassLoader());
            Method method = cls.getMethod("areShadowsCurrentlyBeingRendered");
            return Modifier.isStatic(method.getModifiers()) && method.getReturnType() == boolean.class;
        } catch (Throwable absent) {
            return false;
        }
    }

    private static final class Bridge {
        static boolean areShadowsCurrentlyBeingRendered() {
            return ShadowRenderingState.areShadowsCurrentlyBeingRendered();
        }
    }
}
