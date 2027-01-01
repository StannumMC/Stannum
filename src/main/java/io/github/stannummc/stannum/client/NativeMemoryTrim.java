package io.github.stannummc.stannum.client;

import io.github.stannummc.stannum.Stannum;
import net.minecraft.Util;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import org.lwjgl.system.JNI;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.Platform;
import org.lwjgl.system.jemalloc.JEmalloc;
import org.lwjgl.system.linux.DynamicLinkLoader;

import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

/** Return idle pages left by loading. Neither allocator owns the Java heap. */
public final class NativeMemoryTrim {
    private static final AtomicBoolean PENDING = new AtomicBoolean();

    private NativeMemoryTrim() {}

    public static void onLogin(ClientPlayerNetworkEvent.LoggingIn event) {
        if (!PENDING.compareAndSet(false, true)) return;
        Thread caller = Thread.currentThread();
        try {
            Util.m_183991_().execute(() -> {
                try {
                    // Some packs replace Minecraft's executor with a direct executor.
                    if (Thread.currentThread() != caller) trim();
                } finally {
                    PENDING.set(false);
                }
            });
        } catch (RejectedExecutionException stopped) {
            PENDING.set(false);
        }
    }

    static void trim() {
        try {
            // Do not initialize a different allocator if the user selected a custom one.
            if (MemoryUtil.getAllocator().getClass().getName().equals("org.lwjgl.system.jemalloc.JEmallocAllocator")) {
                int status = JEmalloc.je_mallctl("arena." + JEmalloc.MALLCTL_ARENAS_ALL + ".purge", null, null, null);
                Stannum.LOGGER.debug("jemalloc arena purge returned {}", status);
            }
        } catch (LinkageError | UnsupportedOperationException | SecurityException unavailable) {
            Stannum.LOGGER.debug("jemalloc purge unavailable", unavailable);
        }
        if (Platform.get() == Platform.LINUX) {
            try {
                trimGlibc();
            } catch (LinkageError | UnsupportedOperationException | SecurityException unavailable) {
                Stannum.LOGGER.debug("glibc trim unavailable", unavailable);
            }
        }
    }

    private static void trimGlibc() {
        // Only use an already loaded glibc, never load an alternative C runtime.
        long libc = DynamicLinkLoader.dlopen("libc.so.6",
                DynamicLinkLoader.RTLD_NOLOAD | DynamicLinkLoader.RTLD_LAZY);
        if (libc == 0) return;
        try {
            if (DynamicLinkLoader.dlsym(libc, "gnu_get_libc_version") == 0) return;
            long trim = DynamicLinkLoader.dlsym(libc, "malloc_trim");
            if (trim != 0) {
                // int malloc_trim(size_t pad)
                int result = JNI.invokePI(0L, trim);
                Stannum.LOGGER.debug("glibc malloc_trim returned {}", result);
            }
        } finally {
            DynamicLinkLoader.dlclose(libc);
        }
    }
}
