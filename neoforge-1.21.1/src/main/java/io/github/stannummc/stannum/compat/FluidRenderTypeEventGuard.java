package io.github.stannummc.stannum.compat;

import net.minecraft.world.level.material.FluidState;
import net.neoforged.bus.EventBus;
import net.neoforged.bus.ListenerList;
import net.neoforged.neoforge.common.NeoForge;

import java.lang.reflect.Method;

/** Use the live list so registering or removing a listener takes effect on the next fluid lookup. */
public final class FluidRenderTypeEventGuard {
    public static final String PROPERTY = "stannum.fastFluidRenderTypeEvents";

    private FluidRenderTypeEventGuard() {}

    public static boolean isEnabled() {
        return Boolean.parseBoolean(System.getProperty(PROPERTY, "true"));
    }

    private static ListenerList bind(String event) {
        if (!(NeoForge.EVENT_BUS instanceof EventBus bus)) return null;
        try {
            Class<?> type = Class.forName(event.replace('/', '.'), false, FluidRenderTypeEventGuard.class.getClassLoader());
            Method lookup = EventBus.class.getDeclaredMethod("getListenerList", Class.class);
            if (lookup.trySetAccessible()) return (ListenerList) lookup.invoke(bus, type);
        } catch (ReflectiveOperationException | LinkageError | SecurityException failure) {
            OptimizationWarnings.fallback("FluidRenderTypeEventGuard", event, failure);
        }
        return null;
    }

    private static final class Citadel {
        static final ListenerList LIST = bind(FluidRenderTypeEventBytecodePatcher.CITADEL_EVENT_INTERNAL);
    }

    private static final class Lionfish {
        static final ListenerList LIST = bind(FluidRenderTypeEventBytecodePatcher.LIONFISH_EVENT_INTERNAL);
    }

    public static boolean needsCitadelDispatch(FluidState state) {
        return Citadel.LIST == null || Citadel.LIST.getListeners().length != 0;
    }

    public static boolean needsLionfishDispatch() {
        return Lionfish.LIST == null || Lionfish.LIST.getListeners().length != 0;
    }
}
