package io.github.stannummc.stannum.compat.embeddium;

import net.minecraftforge.fml.loading.FMLLoader;
import net.minecraftforge.fml.loading.LoadingModList;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * Caches Embeddium++ fast-chest mod checks and fixes its crash when Flywheel 1.0+
 * (e.g. bundled inside Superb Warfare 0.8.9+ or Create 6.0+) is installed instead of Flywheel 0.6.
 */
public final class EmbeddiumPlusCompat {
    private static final boolean EBE_INSTALLED;
    private static final MethodHandle FLW06_GET;
    private static final MethodHandle FLW06_BACKEND;
    private static final Object FLW06_OFF;
    private static final MethodHandle FLW10_IS_BACKEND_ON;

    static {
        boolean ebe = false;
        boolean flywheelMod = false;
        boolean chestFlywheelUser = false;
        try {
            LoadingModList list = FMLLoader.getLoadingModList();
            if (list != null) {
                ebe = list.getModFileById("enhancedblockentities") != null;
                flywheelMod = list.getModFileById("flywheel") != null;
                chestFlywheelUser = list.getModFileById("vanillin") != null
                        || list.getModFileById("create") != null;
            }
        } catch (Throwable ignored) {
        }
        EBE_INSTALLED = ebe;

        MethodHandle get06 = null;
        MethodHandle backend06 = null;
        Object off06 = null;
        MethodHandle isOn10 = null;

        if (!ebe && flywheelMod) {
            ClassLoader cl = EmbeddiumPlusCompat.class.getClassLoader();
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            try {
                Class<?> flwCfg = Class.forName("com.jozufozu.flywheel.config.FlwConfig", false, cl);
                Class<?> backendType = Class.forName("com.jozufozu.flywheel.config.BackendType", false, cl);
                get06 = lookup.findStatic(flwCfg, "get", MethodType.methodType(flwCfg));
                backend06 = lookup.findVirtual(flwCfg, "getBackendType", MethodType.methodType(backendType));
                off06 = Enum.valueOf(backendType.asSubclass(Enum.class), "OFF");
            } catch (Throwable ignored) {
                get06 = null;
                backend06 = null;
                off06 = null;
            }

            if (get06 == null && chestFlywheelUser) {
                try {
                    Class<?> mgr10 = Class.forName("dev.engine_room.flywheel.api.backend.BackendManager", false, cl);
                    isOn10 = lookup.findStatic(mgr10, "isBackendOn", MethodType.methodType(boolean.class));
                } catch (Throwable ignored) {
                    isOn10 = null;
                }
            }
        }

        FLW06_GET = get06;
        FLW06_BACKEND = backend06;
        FLW06_OFF = off06;
        FLW10_IS_BACKEND_ON = isOn10;
    }

    private EmbeddiumPlusCompat() {}

    public static boolean canUseOnChests() {
        if (EBE_INSTALLED) {
            return false;
        }
        if (FLW06_GET != null) {
            try {
                Object cfg = FLW06_GET.invoke();
                return FLW06_BACKEND.invoke(cfg) == FLW06_OFF;
            } catch (Throwable ignored) {
                return true;
            }
        }
        if (FLW10_IS_BACKEND_ON != null) {
            try {
                return !(boolean) FLW10_IS_BACKEND_ON.invokeExact();
            } catch (Throwable ignored) {
                return true;
            }
        }
        return true;
    }

    public static boolean canUseOnChestsChloride() {
        return !EBE_INSTALLED;
    }
}
