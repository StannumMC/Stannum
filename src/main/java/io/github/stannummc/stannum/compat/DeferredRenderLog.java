package io.github.stannummc.stannum.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.Util;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.Marker;

import java.util.concurrent.RejectedExecutionException;

public final class DeferredRenderLog {
    private DeferredRenderLog() {}

    public static void debug(Logger logger, Marker marker, String message, Object value) {
        if (RenderSystem.isOnRenderThread() && logger.isDebugEnabled(marker)) {
            try {
                Util.m_183991_().execute(() -> logger.debug(marker, message, value));
                return;
            } catch (RejectedExecutionException stopped) {
                // The game has already shut down its background executor.
            }
        }
        logger.debug(marker, message, value);
    }
}
