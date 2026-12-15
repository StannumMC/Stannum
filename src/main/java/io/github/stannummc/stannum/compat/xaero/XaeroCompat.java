package io.github.stannummc.stannum.compat.xaero;

import io.github.stannummc.stannum.Stannum;
import net.minecraft.client.multiplayer.ClientPacketListener;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * Version-agnostic bridge to Xaero's World Map session cleanup across 1.39.x - 1.47.x+.
 * Avoids hard-linking Xaero classes into ClientLevel when Xaero's World Map is absent or updated.
 */
public final class XaeroCompat {
    private static final MethodHandle CLEANUP_HANDLE = resolveCleanupHandle();

    private XaeroCompat() {}

    private static MethodHandle resolveCleanupHandle() {
        try {
            Class<?> core = Class.forName("xaero.map.core.XaeroWorldMapCore",
                    false, XaeroCompat.class.getClassLoader());
            return MethodHandles.publicLookup().findStatic(
                    core,
                    "onPlayNetHandlerCleanup",
                    MethodType.methodType(void.class, ClientPacketListener.class));
        } catch (Throwable unavailable) {
            return null;
        }
    }

    public static void finishSessionBeforeLocalDisconnect(ClientPacketListener listener) {
        if (CLEANUP_HANDLE == null || listener == null) {
            return;
        }
        try {
            CLEANUP_HANDLE.invokeExact(listener);
        } catch (Throwable error) {
            Stannum.LOGGER.warn("Xaero World Map pre-disconnect cleanup failed", error);
        }
    }
}
